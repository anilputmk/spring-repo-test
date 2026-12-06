# Dawn Idea Chain: Orders API p99 under hard DB connection cap

Status: draft for Studio (requirements only — no implementation yet)  
Main app: Cursor (Grok Build)  
Domain: Software Engineering — Existing Repos / Backend (Spring Kotlin + Postgres)

---

## Chain overview

| Task | Title (short) | Depends on |
|---|---|---|
| **1** | Diagnose & fix Orders lookup p99 breach under `max_connections=15` | Start of chain (prepared brownfield zip) |
| **2** | Stop duplicate side-effects when the payment stub times out under the fixed retry policy | Task 1 final output |
| **3** | Turn latency + correctness into a release gate (k6 assertions + CI job) without flaking on a MacBook/CI budget | Task 2 final output |

Think-ahead: each task leaves a runnable service + evidence the next task can import unchanged and extend.

---

# Task 1 — Start of a chain

## Domain and goal

**Domain:** Backend performance / reliability on an inherited Spring Boot (Kotlin) Orders service with Postgres.

**Goal:** As the on-call backend engineer for the warehouse Orders API, take the inherited `orders-api-brownfield` service that **misses its p99 ≤ 500 ms** budget under the checked-in k6 profile (`20 VUs`, `45 s`, `GET /orders/{id}`), while Postgres is hard-capped at **`max_connections=15`** (Docker). Decide among competing causes — **Hikari pool too small**, **slow primary query**, or **retry amplification under pool wait** — apply a fix that does **not** raise `max_connections`, and hand over: updated service sources, before/after k6 summaries, and a short diagnosis note naming the ruled-out options. Stakeholder: platform lead who will reject any PR that only raises DB or pool limits.

## Apps

- **Main:** Cursor (Grok Build) — read service code, edit retry/pool/query path, run terminal commands, compare before/after.
- **Supporting:**
  - Docker Desktop (or OrbStack) — Postgres with the hard cap; inspect container logs / `max_connections`
  - k6 (CLI; k6 Studio optional to inspect the script) — load profile and p99 gate
  - DataGrip or pgAdmin — `EXPLAIN (ANALYZE, BUFFERS)` on the primary lookup path; confirm the slow alternate path is not the load-script driver
  - (Optional) browser → Actuator `/actuator/prometheus` or `/actuator/metrics` for Hikari wait / retry counters

## Chain

**Start of a chain.**

**Chain vision:**

- **Task 2:** Import Task 1’s final tree unchanged. The payment stub still times out under burst; with retries now “correct,” the gateway books **duplicate charges** because the idempotency key is created inside the retried method. Fix key placement / idempotency without loosening the p99 gate from Task 1.
- **Task 3:** Import Task 2’s final tree. Add a CI release-gate job that fails the build when k6 p99 > 500 ms **or** duplicate-charge counter > 0, and fix any flake caused by shared Docker resources — without raising Postgres `max_connections` or deleting the gate.

## Expertise

**What:** Judging latency under a **hard connection budget** needs more than “make the pool bigger.” You must tell **queueing on Hikari acquire** apart from a **bad plan** and from a **retry storm** that multiplies waiters when acquire times out. The right fix is usually policy (what is retried, where, how many times, with what backoff) and fail-fast acquire — not lifting infra ceilings.

**Why:** Under `max_connections=15`, raising `spring.datasource.hikari.maximum-pool-size` past the remaining headroom fails or starves admin connections. Retries on `SQLTransientConnectionException` / acquire timeout look “resilient” in unit tests (which pass) and only explode under concurrent load. A secondary slow query can distract `EXPLAIN` work while the hot path is a simple PK lookup. Years of on-call work teach you to read pool metrics and attempt counters **before** rewriting SQL.

**Novice:** Sees pool wait timeouts → sets `maximum-pool-size=50` or asks DBA to set `max_connections=100`. Or adds an index on an already-PK lookup. Or removes all retries. Load may look better briefly, or the app fails cold-start / real blips; the platform lead rejects the PR. Expert keeps the cap, collapses nested/broad retries, retries only true transients with a tight budget + jitter, and proves p99 with the **same** k6 script.

**Judgment calls (named options):**

1. Enlarge Hikari pool (blocked / wrong under the hard cap) vs keep pool ≤ available connections and fix waiters another way.
2. Rewrite / index the primary lookup vs prove via `EXPLAIN` that the hot path is already cheap — treat the slow endpoint as a red herring for this load profile.
3. Keep aggressive `@Retryable` on the repository path vs single-layer retry on true transients only, with acquire timeout / fail-fast so retries cannot multiply queue depth.

## Workflow

**Phases (each needs the previous):**

1. **Bring-up and baseline (red):** Start Postgres from `ops/docker-compose.yml`, confirm `SHOW max_connections` = 15. Run `./gradlew bootRun`, run `k6 run load/orders-lookup.js`. Record p99 **above 500 ms** and note error/timeout rate. Unit tests still green — document that.
2. **Separate the three hypotheses:** Check Hikari metrics (pending threads / acquire time). Run `EXPLAIN (ANALYZE, BUFFERS)` on `GET /orders/{id}` SQL — expect index/PK hit. Grep retry config / attempt counters under load — expect attempts ≫ requests if storm.
3. **Decide under constraints:** Platform rule forbids raising `max_connections`. Pool cannot exceed remaining connections after admin reserve. p99 gate and ≤1% error rate both required. Pick the option evidence supports (expected: retry amplification under pool wait).
4. **Implement the fix in Cursor:** Change retry policy / placement / acquire timeout (not the Docker cap). Keep a way to show broken vs fixed only if it does not pre-answer the diagnosis (prefer fixing the inherited broken defaults in place).
5. **Verify and hand over:** Re-run the **same** k6 script — p99 ≤ 500 ms, errors ≤ 1%. Re-check `max_connections` still 15. Write `docs/DIAGNOSIS.md` with ruled-out options + evidence. Export final tree as output.

**Rising complexity:** Phase 1 is mechanical but proves tests-green / load-red. Phase 2 needs tool literacy to avoid the red herring. Phase 3 is the expertise gate (constraints kill naive fixes). Phase 4 is a small code change that must match the decision. Phase 5 is the stakeholder proof.

**Constraints that kill options:**

- Postgres `max_connections=15` immutable for this task.
- Hikari `maximum-pool-size` must leave headroom (e.g. ≤ 10) for admin/`psql`.
- Same k6 script and **500 ms** p99 budget before and after.
- Must not “fix” by lowering VUs or deleting assertions.
- Accuracy: order payload for existing IDs unchanged.

**Est. recording length:** ~30–40 minutes (incl. intro/epilogue), if brownfield already runs.

## Files

### Starting input (Input 1 — prepared **before approval / recording**)

**Not a blank Spring Initializr.** The flawed service must already boot and **miss p99 under load** when you run it. Building the bug on camera is ineligible; diagnosing and fixing on camera is the task.

This workspace (`spring-test-demo`) **is** Input 1 once baseline FAIL is proven:

| Path | What’s wrong / why it’s there |
|---|---|
| `ops/docker-compose.yml` | Postgres 16; **`max_connections=15`** hard cap (must not be “fixed”) |
| `build.gradle.kts`, `src/main/kotlin/...` | Spring Boot 4 / Kotlin app that boots |
| `src/main/kotlin/.../order/*` | `GET /orders/{id}` + JDBC repo with **aggressive `@Retryable`** (load-only failure) |
| `GET /orders/reports/search` | Unindexed `LIKE` report — **red herring** for EXPLAIN |
| `src/main/resources/application.yaml` | Hikari `maximum-pool-size: 10`, `connection-timeout: 250ms`, retry 8× / 25ms |
| `schema.sql`, `data.sql` | Synthetic orders + events (no PII) |
| `src/test/kotlin/...` | Tests **green** on H2 (hide the load-only failure) |
| `load/orders-lookup.py` | 20 VUs, 45 s, asserts p99 ≤ 500 ms (**fails** on baseline) |
| `load/orders-lookup.js` | Optional k6 twin of the same profile |
| `docs/PLATFORM_RULES.md` | Do not raise `max_connections`; p99 500 ms; error rate ≤ 1% |
| `README.md` | How to start Docker, app, load script |

Licence: synthetic MIT-style project; no secrets; no real customer data.

**Not in input:** the chosen fix, a pre-solved “fixed” branch as the only tree, or raised `max_connections`.

**Baseline proof (required before claiming Input 1 ready):**

```bash
docker compose -f ops/docker-compose.yml up -d
./gradlew bootRun
python3 load/orders-lookup.py --out load/results-before.json   # expect exit 1, p99 > 500
```

### Final output (Output 1)

| Path | What changes |
|---|---|
| Same tree as Input 1 | Retry/pool-acquire policy fixed; Docker cap untouched |
| `docs/DIAGNOSIS.md` | Three hypotheses, evidence, decision |
| `load/results-before.json` (or stdout captured in docs) | Baseline p99 over budget |
| `load/results-after.json` | p99 ≤ 500 ms, errors ≤ 1% |
| `README.md` | Updated run / verify notes |

---

# Task 2 — Continuing the chain (planned; not recording yet)

## Domain and goal

**Goal:** As backend engineer, using **Task 1 final output unchanged** as the starting service, stop **duplicate payment bookings** when the payment stub answers after client timeout under burst (`50` concurrent create-order calls). p99 gate from Task 1 must still pass. Stakeholder: payments lead who treats duplicate `charge_id` rows as a Sev-1.

## Apps

Main: Cursor. Supporting: Docker Desktop, k6 (add `load/orders-create-burst.js`), DataGrip/pgAdmin (count charges).

## Expertise (sketch)

**What:** Idempotency key must be created **once outside** the retried call; keys inside `@Retryable` methods re-book.  
**Novice:** Disables retries again (regresses Task 1 p99) or “dedupes in the DB later.”

## Files (sketch)

- **Input:** Task 1 output tree + stub payment gateway that books then delays.  
- **Output:** Key moved outside retry; burst script shows **1 charge per order**; Task 1 k6 still green.

---

# Task 3 — Continuing the chain (planned; not recording yet)

## Domain and goal

**Goal:** As platform engineer, turn Task 2’s latency + duplicate-charge checks into a **CI release gate** (GitHub Actions) that fails the PR when p99 > 500 ms or duplicate charges > 0. Fix any flake from Docker resource contention **without** removing the gate or raising `max_connections`. Stakeholder: QA lead who will not merge without the gate.

## Apps

Main: Cursor. Supporting: Docker Desktop, k6, browser (Actions log) / `gh` as needed.

## Files (sketch)

- **Input:** Task 2 output tree.  
- **Output:** `.github/workflows/load-gate.yml`, stabilized scripts, short `docs/RELEASE_GATE.md` with pass/fail evidence from a local `act` or pushed run.

---

## Alignment with Dawn complexity rules (self-check)

| Rule | How Task 1 satisfies it |
|---|---|
| Not a blank Initializr | Brownfield with planted load-only failure |
| Not “generic slow query” | Hard cap + three named causes + numeric gate + novice trap |
| Naive fix fails | Raising pool / `max_connections` / indexing PK path ruled out |
| Evidence on camera | k6 before/after, EXPLAIN, pool/retry metrics |
| ~30–35 min core work | Diagnosis heavy; code change small |
| Main app = Cursor | Edits + terminal + reasoning centered there |
| Free / synthetic files | No PII; MIT/Apache synthetic repo |
| Chain continuity | Outputs are exact inputs to Task 2/3 |

## Still to lock with you (requirements)

1. Confirm **p99 = 500 ms**, **~20 VUs / ~45 s**, **`max_connections=15`**.
2. Confirm Task 1 planted cause = **retry storm under pool wait** (vs you want a different primary cause).
3. Confirm chain Task 2 = **idempotency / duplicate charges**, Task 3 = **CI load gate** — or swap priorities.
4. Confirm supporting DB app: **DataGrip** vs **pgAdmin**.
5. Confirm starting materials will be built in **this** repo (`spring-test-demo`) as Input 1 before any recording.
