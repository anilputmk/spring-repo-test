# Spec: Spring Data JPA, Hibernate & Flyway Migration — V1

Status: implemented  
Related: `spec/SPEC.md`, `docs/PLATFORM_RULES.md`

## Objective

Migrate the Orders API persistence layer from raw `JdbcClient` + destructive `spring.sql.init` SQL scripts to **Spring Data JPA / Hibernate** with **Flyway** versioned migrations and standard Spring Data repositories, while preserving the existing HTTP API contract, observability metrics, and p99 latency / connection-pool constraints.

**User:** Backend engineer maintaining and load-testing `orders-api`.

**Why:**
- Current code uses `spring-boot-starter-data-jdbc` and a hand-written `OrderRepository` class with raw SQL and embedded Micrometer/timing logic.
- Schema setup relies on `spring.sql.init.mode: always` with `DROP TABLE IF EXISTS`, which destroys data on every boot and provides no schema version tracking.
- `order_events` has no domain entity or repository, and test coverage lacks repository and HTTP endpoint verification.

## Tech Stack

| Layer | Choice |
|---|---|
| Language | Kotlin 2.2.21 (Java 21 toolchain) |
| Framework | Spring Boot 4.0.10 |
| Persistence / ORM | `spring-boot-starter-data-jpa` (Hibernate ORM + Spring Data JPA) |
| Kotlin JPA Support | `kotlin("plugin.jpa")` + `allOpen` (`@Entity`, `@MappedSuperclass`, `@Embeddable`) |
| DB Migrations | `spring-boot-starter-flyway` + `org.flywaydb:flyway-database-postgresql` |
| Production DB | PostgreSQL 16 (`ops/docker-compose.yml`, `max_connections=15` — immutable) |
| Test DB | H2 in-memory (`MODE=PostgreSQL`) running portable Flyway V1 schema + test fixtures |
| Observability | Spring Boot Actuator + Micrometer Prometheus (`orders.lookup.attempts`) |
| Load Testing | `load/orders-lookup.py` (and `load/orders-lookup.js`) |

## Commands

```bash
# 1. Start fresh Postgres (clean volume so Flyway initializes schema + seed from V1)
docker compose -f ops/docker-compose.yml down -v
docker compose -f ops/docker-compose.yml up -d
docker compose -f ops/docker-compose.yml exec postgres psql -U app -d orders_db -c "SHOW max_connections;"

# 2. Build & run all automated tests (H2 in-memory, no Docker required)
./gradlew test

# 3. Run application locally (executes Flyway V1 schema + V2 seed against Postgres)
./gradlew bootRun

# 4. Smoke-check endpoints & Flyway history
curl -s http://127.0.0.1:8080/orders/1 | python3 -m json.tool
curl -s "http://127.0.0.1:8080/orders/reports/search?needle=event-1" | python3 -m json.tool
docker compose -f ops/docker-compose.yml exec postgres psql -U app -d orders_db -c "SELECT version, description, success FROM flyway_schema_history;"

# 5. Load test against Postgres (must pass: p99 <= 500ms, error_rate <= 1%)
python3 load/orders-lookup.py --out load/results-after-jpa.json
```

## Project Structure

```
build.gradle.kts                                         → JPA starter, Flyway + Postgres module, Kotlin JPA/allOpen plugins
src/main/kotlin/com/example/test/demo/
  DemoApplication.kt                                     → Spring Boot entry point
  order/
    api/controller/OrderController.kt                    → Read-only REST endpoints (unchanged paths & payloads)
    entity/Order.kt                                      → @Entity mapped to `orders`
    entity/OrderEvent.kt                                 → @Entity mapped to `order_events` (@ManyToOne LAZY → Order)
    model/OrderModels.kt                                 → Immutable DTOs: OrderResponse, SlowReportResponse
    repository/OrderRepository.kt                        → interface OrderRepository : JpaRepository<Order, Long>
    repository/OrderEventRepository.kt                   → interface OrderEventRepository : JpaRepository<OrderEvent, Long>
    service/OrderService.kt                              → @Transactional(readOnly = true), metrics, timing, DTO mapping
src/main/resources/
  application.yaml                                       → JPA (ddl-auto: validate, open-in-view: false, UTC), Flyway config
  db/migration/V1__create_orders_and_order_events.sql    → Portable SQL DDL (Postgres 16 & H2 compatible)
  db/seed/V2__seed_orders_and_order_events.sql           → Postgres 500 orders + 20,000 events seed (local/Postgres only)
src/test/kotlin/com/example/test/demo/
  DemoApplicationTests.kt                                → Full SpringBootTest context + MockMvc endpoint tests (H2 + Flyway V1)
  order/model/OrderResponseTest.kt                       → DTO mapping unit test
  order/repository/OrderRepositoryTest.kt                → @DataJpaTest for OrderRepository & OrderEventRepository
src/test/resources/
  application-test.yaml (or @DynamicPropertySource)      → H2 PostgreSQL mode, Flyway locations=classpath:db/migration only
```

Removed legacy files:
- `src/main/resources/schema.sql`
- `src/main/resources/data.sql`
- `src/test/resources/schema-h2.sql`
- `src/test/resources/data-h2.sql`

## Code Style

Kotlin idioms with Hibernate-safe entity classes (never `data class` for `@Entity`), constructor injection, and thin Spring Data JPA repository interfaces:

```kotlin
@Entity
@Table(name = "orders")
class Order(
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	val id: Long? = null,

	@Column(name = "customer_code", nullable = false, length = 64)
	val customerCode: String,

	@Column(name = "status", nullable = false, length = 32)
	val status: String,

	@Column(name = "total_cents", nullable = false)
	val totalCents: Long,

	@Column(name = "created_at", nullable = false)
	val createdAt: Instant = Instant.now(),
)

interface OrderRepository : JpaRepository<Order, Long>

interface OrderEventRepository : JpaRepository<OrderEvent, Long> {
	fun countByPayloadContaining(needle: String): Long

	@Query(
		"""
		SELECT e.order.id
		FROM OrderEvent e
		WHERE e.payload LIKE CONCAT('%', :needle, '%')
		ORDER BY e.createdAt DESC
		""",
	)
	fun findSampleOrderIdsByPayloadContaining(
		@Param("needle") needle: String,
		pageable: Pageable,
	): List<Long>
}
```

Key conventions:
- Entities are regular classes (opened by `allOpen` plugin) with explicit `@Column` mappings; no `data class` on `@Entity`.
- DTOs (`OrderResponse`, `SlowReportResponse`) remain immutable `data class`es.
- Repositories are pure Spring Data JPA interfaces — no `JdbcClient`, no `MeterRegistry`, no timing logic inside repositories.
- Service layer owns `@Transactional(readOnly = true)`, Micrometer counter (`orders.lookup.attempts`), `elapsedMs` measurement, and entity-to-DTO mapping.
- `spring.jpa.open-in-view: false` is enforced so DB connections are released immediately after transactions finish.
- `spring.jpa.hibernate.ddl-auto: validate` ensures entity mappings always match Flyway migrations.

## Testing Strategy

| Level | Scope | Runtime DB | Location |
|---|---|---|---|
| Unit | `OrderResponse.from(order)` DTO mapping | None | `src/test/kotlin/.../order/model/OrderResponseTest.kt` |
| Repository Slice (`@DataJpaTest`) | `OrderRepository.findById`, `OrderEventRepository.countByPayloadContaining`, top-5 `findSampleOrderIdsByPayloadContaining` ordering, Hibernate schema validation against Flyway V1 | H2 (`MODE=PostgreSQL`) + Flyway `db/migration` | `src/test/kotlin/.../order/repository/OrderRepositoryTest.kt` |
| Integration (`@SpringBootTest` + MockMvc) | Context load, `GET /orders/{id}` (200 JSON payload + 404), `GET /orders/reports/search` (200 JSON payload), `orders.lookup.attempts` metric increment | H2 (`MODE=PostgreSQL`) + Flyway `db/migration` | `src/test/kotlin/.../DemoApplicationTests.kt` |
| Load Verification | `load/orders-lookup.py` against live Docker Postgres (`max_connections=15`) verifying p99 ≤ 500 ms and error rate ≤ 1% | PostgreSQL 16 (Docker) | Manual verification step |

## Boundaries

- **Always:**
  - Keep `ops/docker-compose.yml` Postgres `max_connections=15` unchanged.
  - Keep Hikari pool settings within `docs/PLATFORM_RULES.md` (`maximum-pool-size: 4`, `minimum-idle: 4`, `connection-timeout: 250`).
  - Keep `spring.jpa.open-in-view: false` and `spring.jpa.hibernate.ddl-auto: validate`.
  - Preserve exact JSON response schemas for `GET /orders/{id}` and `GET /orders/reports/search`, and preserve `/actuator/prometheus` `orders.lookup.attempts`.
  - Run `./gradlew test` before completing any task, and run the Postgres load test as final verification.
- **Ask first:**
  - Adding any runtime dependency beyond Spring Data JPA / Hibernate, Kotlin JPA/allOpen plugins, and Flyway (+ Postgres Flyway module).
  - Changing Hikari pool sizing, Tomcat thread settings, or load test budgets.
  - Modifying existing REST URLs or JSON field names.
- **Never:**
  - Raise Postgres `max_connections` in `ops/docker-compose.yml`.
  - Use `ddl-auto: update` or `create-drop` in `application.yaml`.
  - Use `DROP TABLE` in Flyway migrations.
  - Use Kotlin `data class` for `@Entity` classes.
  - Commit generated load-test output files or secrets.

## Success Criteria

1. `build.gradle.kts` uses `spring-boot-starter-data-jpa`, `spring-boot-starter-flyway`, `flyway-database-postgresql`, and Kotlin `plugin.jpa` + `allOpen`; `spring-boot-starter-data-jdbc` is removed.
2. `schema.sql`, `data.sql`, `schema-h2.sql`, and `data-h2.sql` are removed and replaced by Flyway migrations (`db/migration/V1__create_orders_and_order_events.sql` and `db/seed/V2__seed_orders_and_order_events.sql`).
3. `Order` and `OrderEvent` are JPA `@Entity` classes validated at startup by `spring.jpa.hibernate.ddl-auto: validate`, with `spring.jpa.open-in-view: false`.
4. `OrderRepository` and `OrderEventRepository` are standard Spring Data `JpaRepository` interfaces with zero `JdbcClient` usage.
5. `OrderService` owns `@Transactional(readOnly = true)`, `orders.lookup.attempts` metric recording, and `elapsedMs` timing.
6. `./gradlew test` passes cleanly without Docker (H2 runs Flyway V1 + JPA validation + repository and HTTP integration tests).
7. Against a fresh Docker Postgres (`max_connections=15`), `./gradlew bootRun` applies Flyway V1 + V2 cleanly, `GET /orders/1` and `GET /orders/reports/search` return expected JSON payloads, and `python3 load/orders-lookup.py` passes (`p99 <= 500ms`, `error_rate <= 1%`).

## Out of Scope (Deferred)

- Write / CRUD endpoints (`POST /orders`, `PUT`, `DELETE`) — deferred to a future version.
- Testcontainers PostgreSQL in `./gradlew test` — deferred to keep CI fast and Docker-free.
- Adding an index on `order_events.payload` — intentionally kept unindexed (red-herring slow report path).
- Second-level Hibernate caching or Redis caching.
- Spring Data JPA auditing (`@CreatedDate` / `@LastModifiedDate`) or optimistic locking (`@Version`).

## Open Questions

None — all design decisions (Flyway, separate seed location, H2 in-memory tests, read-only endpoints) were confirmed prior to drafting.
