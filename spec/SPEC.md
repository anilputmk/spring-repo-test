# Spec: p99 Latency Diagnose & Fix Demo — V1

## Objective

Build a small Spring Boot (Kotlin) order-lookup service that **reproducibly misses a numeric p99 latency budget under moderate local load**, with a **hard Postgres connection cap** that forbids “just enlarge the pool.” An engineer (or agent) must:

1. Run a local load test and observe p99 over budget.
2. Choose among competing causes (pool sizing vs slow query vs retry storm).
3. Apply a code/config fix that does **not** raise `max_connections`.
4. Re-run the same load test and prove p99 is back under budget.

**User:** backend engineer practicing diagnose → root-cause → fix → verify on a MacBook Pro.

**Success:** before-fix red, after-fix green against the same scripted load profile and p99 threshold — documented with commands anyone can re-run.

### Fit of `/Users/anilp/code/mercor/spring-retry-storm-demo`

| Aspect | Sample repo | This project need |
|---|---|---|
| Language / build | Java + Maven | Kotlin + Gradle (this workspace) |
| Persistence | None (FakeGateway stub) | Postgres in Docker with hard `max_connections` |
| Failure mode | Educational retry-count scenarios | Live p99 breach under load |
| Load test | None | Local tool + numeric budget |
| Hard limit | N/A | Already present in `ops/docker-compose.yml` (`max_connections=15`) |

**Decision:** do **not** use that repo as the codebase. Reuse its **lesson** (nested / overly broad retries multiply load and create a storm) as the primary planted root cause inside **this** workspace (`spring-test-demo`), which already has the Postgres hard cap and Kotlin/Spring stack.

## Tech Stack

| Piece | Choice |
|---|---|
| Language | Kotlin 2.2.x |
| Framework | Spring Boot 4.x (existing workspace) |
| Web | Spring MVC (blocking) — matches connection-pool contention demos |
| DB | PostgreSQL 16 via Docker Compose |
| Access | Spring Data JDBC + HikariCP (no JPA for V1) |
| Observability | Actuator + Micrometer Prometheus (already on classpath) |
| Load test | k6 (install via Homebrew; script in-repo) |
| Retry | Spring Retry / `@Retryable` (or Resilience4j) on the DB/client path — planted bug |

Kafka / Kafka Streams remain on the classpath but are **out of the critical path for V1**.

## Commands

```bash
# Infra
docker compose -f ops/docker-compose.yml up -d

# App
./gradlew bootRun

# Unit / integration tests
./gradlew test

# Load test (before and after fix) — prints p99; exit non-zero if over budget
k6 run load/orders-lookup.js

# Verify Postgres hard cap still in force (must stay ≤ 15)
docker exec $(docker compose -f ops/docker-compose.yml ps -q postgres) \
  psql -U app -d orders_db -c "SHOW max_connections;"
```

Exact p99 threshold and VU/duration live in `load/orders-lookup.js` and are listed under Success Criteria.

## Project Structure

```
ops/
  docker-compose.yml          # Postgres max_connections=15 (immutable hard limit)
src/main/kotlin/.../
  DemoApplication.kt
  order/api/controller/       # HTTP controllers
  order/model/                # DTOs / domain records
  order/service/              # Application services
  order/repository/           # JDBC + planted retry path
src/main/resources/
  application.yaml            # Hikari sizing, timeouts, retry settings
  schema.sql / data.sql       # Seed orders + optional slow-path table
src/test/kotlin/.../          # Unit + @SpringBootTest verifying fix behavior
load/
  orders-lookup.js            # k6 script with fixed VU profile + p99 assert
spec/
  SPEC.md                     # This document
docs/
  DIAGNOSIS.md                # Competing hypotheses + how to distinguish them
```

## Code Style

Kotlin, Spring Boot idioms, explicit package names, constructor injection.

```kotlin
@RestController
@RequestMapping("/orders")
class OrderController(private val orderService: OrderService) {
    @GetMapping("/{id}")
    fun get(@PathVariable id: Long): OrderResponse =
        orderService.findById(id)
}

@Service
class OrderService(
    private val orderRepository: OrderRepository,
    private val paymentClient: PaymentClient, // optional secondary call that may retry
) {
    fun findById(id: Long): OrderResponse {
        val order = orderRepository.findById(id)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)
        // Planted issue area: retries / pool wait / optional secondary path
        return OrderResponse.from(order)
    }
}
```

- Prefer `data class` DTOs; no Lombok in new Kotlin code.
- Config via `application.yaml` + `@ConfigurationProperties` where helpful.
- Keep the “broken” and “fixed” behaviors switchable via a single profile or property so the demo can show red → green without rewriting history (`app.demo.mode=broken|fixed` or equivalent).

## Testing Strategy

| Level | What | Where |
|---|---|---|
| Unit | Retry policy does not retry non-transient failures; pool size ≤ hard cap | `src/test/kotlin` |
| Integration (`@SpringBootTest` + Testcontainers or compose Postgres) | Endpoint returns 200; under synthetic pool pressure, fixed mode avoids retry amplification | `src/test/kotlin` |
| Load (manual / scripted) | k6 asserts p99 ≤ budget; same script for before/after | `load/orders-lookup.js` |

Coverage goal for V1: exercise the planted bug path and the fix path in automated tests; full MacBook load proof is via k6, not CI wall-clock.

## Boundaries

- **Always:**
  - Keep `postgres.max_connections=15` unchanged.
  - Keep Hikari `maximum-pool-size` ≤ available connections after reserving a few for admin/debug.
  - Run `./gradlew test` before claiming done; run k6 before and after the fix.
  - Document how to distinguish pool wait vs slow query vs retry storm in `docs/DIAGNOSIS.md`.

- **Ask first:**
  - Adding new runtime dependencies beyond Spring Data JDBC / Spring Retry (or Resilience4j).
  - Changing the p99 budget or load profile.
  - Introducing Redis, Kafka in the hot path, or async/reactive rewrite of the endpoint.

- **Never:**
  - Raise Docker `max_connections` as the “fix.”
  - “Fix” by lowering load or disabling the load-test assertion.
  - Commit secrets or change git config.
  - Port the entire `spring-retry-storm-demo` Java/Maven experiment into this repo.

## Planted Failure Model (V1)

Under moderate concurrent GETs to `/orders/{id}`:

1. **Primary root cause (correct fix target):** aggressive retries on transient DB acquisition / query failures (or timeouts) while the Hikari pool is already near the hard cap → **retry storm** queues more work, connection wait time explodes, **p99 blows the budget**.
2. **Red herring A — pool sizing:** pool looks “too small”; enlarging it beyond what `max_connections` allows is **forbidden** / fails. Correct pool size stays within the cap; the fix is not “make pool huge.”
3. **Red herring B — slow query path:** a deliberately slower alternate query or endpoint exists so diagnosis must check `EXPLAIN` / query timing and show it is not the p99 driver under the load script’s primary path.

**Intended fix (direction, not implementation detail):** remove or collapse nested retries; retry only true transients with jitter/backoff and a tight budget; fail fast on pool exhaustion; optionally add a short acquire timeout + bulkhead so retries cannot multiply waiting threads. Do **not** raise `max_connections`.

## Success Criteria

Concrete and testable:

1. `docker compose -f ops/docker-compose.yml up -d` brings up Postgres with `max_connections=15`.
2. Broken mode: `k6 run load/orders-lookup.js` reports **p99 > 500 ms** (or the threshold checked into the script) under the checked-in VU profile (target: ~20–40 VUs for ~30–60s on a MacBook Pro — final numbers tuned once, then frozen in-script).
3. Fixed mode: same k6 script reports **p99 ≤ 500 ms** (same threshold) and error rate ≤ 1%.
4. Automated tests pass in fixed mode and assert that broken-mode retry amplification is detectable (e.g. attempt counter / metric).
5. `docs/DIAGNOSIS.md` lists the three hypotheses and the evidence that rules two out.
6. Raising `max_connections` is never part of the fix diff.

## Out of Scope (Deferred)

- Kafka / streams on the request path — not needed for the pool/retry demo.
- Full distributed tracing UI (Jaeger/Zipkin) — Actuator metrics enough for V1.
- Multi-instance / Kubernetes deployment.
- Reactive WebFlux rewrite.
- Copying or vendoring `spring-retry-storm-demo` scenarios s1–s15.
- CI gating on MacBook p99 numbers (machine-dependent); CI runs unit/integration only.

## Open Questions

1. **p99 budget:** Is **500 ms** the right numeric target for MacBook Pro local, or do you want tighter (e.g. 200 ms) / looser (1 s)?
2. **Load tool:** Confirm **k6**; alternatives are `hey` or Gatling if you prefer zero JS.
3. **Broken/fixed switch:** Prefer Spring profile (`broken` / `fixed`) or a single `app.demo.mode` property?
4. **Workspace:** Confirm all work lands in `spring-test-demo` (this repo), not a fork of `spring-retry-storm-demo`.
5. **Secondary planted service:** Include a stub HTTP “payment” call with retries (closer to the sample repo), or keep retries only on the DB/pool path for a sharper lesson?
