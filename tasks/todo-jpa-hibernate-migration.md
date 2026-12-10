# Tasks: Spring Data JPA, Hibernate & Flyway Migration

Source plan: `tasks/plan-jpa-hibernate-migration.md`  
Source spec: `spec/SPEC-jpa-hibernate-migration.md`  
Status: **Proposed — awaiting human approval**

**Per-task discipline (required for every task):**
1. Implement the task changes
2. Add/update tests covering the task
3. Compile & run `./gradlew test` (must exit 0)
4. Review `git status` / `git diff` and create an atomic local git commit before starting the next task

---

## Task 1: Add Flyway migrations (`V1` schema + `V2` seed) and disable `spring.sql.init`

**Description:** Add Flyway (`spring-boot-starter-flyway` + `flyway-database-postgresql`) to `build.gradle.kts`, create portable SQL DDL in `db/migration/V1__create_orders_and_order_events.sql` and Postgres seed data in `db/seed/V2__seed_orders_and_order_events.sql`, configure `spring.flyway` in `application.yaml` with `spring.sql.init.mode: never` (so legacy SQL files are not executed while kept on disk until Task 6), and update `DemoApplicationTests` so H2 runs Flyway V1 and verifies the migrated tables exist.

**Acceptance criteria:**
- [x] `build.gradle.kts` includes Flyway starter and PostgreSQL Flyway module
- [x] `db/migration/V1__create_orders_and_order_events.sql` creates `orders` and `order_events` using SQL compatible with both PostgreSQL 16 and H2 (`MODE=PostgreSQL`) with no `DROP TABLE`
- [x] `db/seed/V2__seed_orders_and_order_events.sql` seeds 500 orders and 20,000 events and advances the `orders` identity sequence (`pg_get_serial_sequence`)
- [x] `application.yaml` sets `spring.sql.init.mode: never` and `spring.flyway.locations: classpath:db/migration,classpath:db/seed`
- [x] `DemoApplicationTests` overrides `spring.flyway.locations` to `classpath:db/migration` on H2, removes `@Sql`, and asserts Flyway V1 applied cleanly
- [x] Legacy SQL files remain untouched on disk until cleanup in Task 6

**Verification:**
- [x] Tests pass: `./gradlew test`
- [x] Build succeeds: `./gradlew compileKotlin compileTestKotlin`
- [x] Git commit: atomic commit for Task 1 after green test run

**Dependencies:** None

**Files likely touched:**
- `build.gradle.kts`
- `src/main/resources/application.yaml`
- `src/main/resources/db/migration/V1__create_orders_and_order_events.sql` (new)
- `src/main/resources/db/seed/V2__seed_orders_and_order_events.sql` (new)
- `src/test/kotlin/com/example/test/demo/DemoApplicationTests.kt`

**Estimated scope:** M (5 files)

---

## Task 2: Switch to Spring Data JPA / Hibernate, configure Kotlin JPA plugins, and add `Order` & `OrderEvent` entities

**Description:** Replace `spring-boot-starter-data-jdbc` (and its test starter) with `spring-boot-starter-data-jpa` and `spring-boot-starter-data-jpa-test`, enable `kotlin("plugin.jpa")` and `allOpen` for JPA annotations, configure `spring.jpa` in `application.yaml` (`hibernate.ddl-auto: validate`, `open-in-view: false`, UTC JDBC timezone), and introduce Hibernate-safe `@Entity` classes `Order` and `OrderEvent` (with `@ManyToOne(fetch = FetchType.LAZY)`). Prove schema validation and entity persistence via a `@DataJpaTest` slice test.

**Acceptance criteria:**
- [x] `build.gradle.kts` removes `spring-boot-starter-data-jdbc` / `-test`, adds `spring-boot-starter-data-jpa` / `-test`, and configures `kotlin("plugin.jpa")` + `allOpen` (`@Entity`, `@MappedSuperclass`, `@Embeddable`)
- [x] `application.yaml` sets `spring.jpa.hibernate.ddl-auto: validate`, `spring.jpa.open-in-view: false`, and `spring.jpa.properties.hibernate.jdbc.time_zone: UTC`
- [x] `Order` and `OrderEvent` under `order/entity/` are regular Kotlin classes (not `data class`) with explicit `@Table`, `@Id`, `@GeneratedValue(strategy = GenerationType.IDENTITY)`, `@Column`, and `@ManyToOne(fetch = FetchType.LAZY)` mappings
- [x] `@DataJpaTest` (`OrderEntityMappingTest`) validates entity mappings against Flyway V1 on H2 and persists/reloads an `Order` with an associated `OrderEvent`

**Verification:**
- [x] Tests pass: `./gradlew test`
- [x] Build succeeds: `./gradlew compileKotlin compileTestKotlin`
- [x] Git commit: atomic commit for Task 2 after green test run

**Dependencies:** Task 1

**Files likely touched:**
- `build.gradle.kts`
- `src/main/resources/application.yaml`
- `src/main/kotlin/com/example/test/demo/order/entity/Order.kt` (new)
- `src/main/kotlin/com/example/test/demo/order/entity/OrderEvent.kt` (new)
- `src/test/kotlin/com/example/test/demo/order/entity/OrderEntityMappingTest.kt` (new)

**Estimated scope:** M (5 files)

---

## Checkpoint 1: Foundation

- [x] Flyway V1 runs cleanly on H2 and Hibernate `ddl-auto: validate` passes
- [x] Tasks 1 and 2 committed individually with green `./gradlew test`
- [x] Hikari pool settings and `ops/docker-compose.yml` unchanged

---

## Task 3: Add `OrderEventRepository` (`JpaRepository`) and migrate `OrderService.slowReport`

**Description:** Create the standard Spring Data JPA `OrderEventRepository` interface for `order_events`, migrate `OrderService.slowReport` to use `OrderEventRepository` inside `@Transactional(readOnly = true)` (moving `elapsedMs` measurement to `OrderService`), remove `countEventsMatching` and `SlowReportRow` from the legacy `OrderRepository`, and add `@DataJpaTest` coverage for event count and top-5 newest `orderId` projection.

**Acceptance criteria:**
- [ ] `OrderEventRepository` extends `JpaRepository<OrderEvent, Long>` with `countByPayloadContaining(needle: String): Long` and `findSampleOrderIdsByPayloadContaining(needle: String, pageable: Pageable): List<Long>`
- [ ] `OrderService.slowReport` is `@Transactional(readOnly = true)`, measures `elapsedMs`, and returns `SlowReportResponse` using `OrderEventRepository` (top 5)
- [ ] `countEventsMatching` and `SlowReportRow` are removed from `OrderRepository.kt`
- [ ] `OrderEventRepositoryTest` (`@DataJpaTest`) verifies exact match counts, empty match case, and descending `createdAt` top-5 limit

**Verification:**
- [ ] Tests pass: `./gradlew test`
- [ ] Build succeeds: `./gradlew compileKotlin compileTestKotlin`
- [ ] Git commit: atomic commit for Task 3 after green test run

**Dependencies:** Task 2

**Files likely touched:**
- `src/main/kotlin/com/example/test/demo/order/repository/OrderEventRepository.kt` (new)
- `src/main/kotlin/com/example/test/demo/order/service/OrderService.kt`
- `src/main/kotlin/com/example/test/demo/order/repository/OrderRepository.kt`
- `src/test/kotlin/com/example/test/demo/order/repository/OrderEventRepositoryTest.kt` (new)

**Estimated scope:** M (4 files)

---

## Task 4: Convert `OrderRepository` to `JpaRepository<Order, Long>` and migrate `OrderService.findById`

**Description:** Replace the hand-rolled `JdbcClient`-based `OrderRepository` class with `interface OrderRepository : JpaRepository<Order, Long>`. Move `@Transactional(readOnly = true)` and the `orders.lookup.attempts` Micrometer counter into `OrderService.findById` using `findByIdOrNull(id)`. Remove the duplicate non-entity `data class Order` from `OrderModels.kt`, update `OrderResponse.from` to accept `order.entity.Order`, and add `@DataJpaTest` + updated unit test coverage.

**Acceptance criteria:**
- [ ] `OrderRepository` is `interface OrderRepository : JpaRepository<Order, Long>` with zero `JdbcClient` or `MeterRegistry` usage in `order/repository/`
- [ ] `OrderModels.kt` contains only DTOs (`OrderResponse`, `SlowReportResponse`); `OrderResponse.from(order: Order)` maps from `order.entity.Order`
- [ ] `OrderService.findById` is `@Transactional(readOnly = true)`, increments `orders.lookup.attempts`, calls `orderRepository.findByIdOrNull(id)`, and throws 404 `ResponseStatusException` when absent
- [ ] `OrderRepositoryTest` (`@DataJpaTest`) verifies `findById` found & missing cases, and `OrderResponseTest` passes against `order.entity.Order`

**Verification:**
- [ ] Tests pass: `./gradlew test`
- [ ] Build succeeds: `./gradlew compileKotlin compileTestKotlin`
- [ ] Manual check: grep confirms zero `JdbcClient` imports remain in `src/main`
- [ ] Git commit: atomic commit for Task 4 after green test run

**Dependencies:** Task 3

**Files likely touched:**
- `src/main/kotlin/com/example/test/demo/order/repository/OrderRepository.kt`
- `src/main/kotlin/com/example/test/demo/order/model/OrderModels.kt`
- `src/main/kotlin/com/example/test/demo/order/service/OrderService.kt`
- `src/test/kotlin/com/example/test/demo/order/model/OrderResponseTest.kt`
- `src/test/kotlin/com/example/test/demo/order/repository/OrderRepositoryTest.kt` (new)

**Estimated scope:** M (5 files)

---

## Checkpoint 2: Repositories & Service

- [ ] Both `OrderRepository` and `OrderEventRepository` are standard Spring Data `JpaRepository` interfaces
- [ ] Zero `JdbcClient` usage remains in `src/main`
- [ ] All unit & `@DataJpaTest` suites pass; Tasks 3 and 4 committed cleanly

---

## Task 5: Add `@SpringBootTest` + MockMvc HTTP & metric integration tests

**Description:** Expand `DemoApplicationTests` with MockMvc integration tests backed by H2 + Flyway V1 (and seeded via `OrderRepository` / `OrderEventRepository`) to verify the HTTP contract for `GET /orders/{id}` (200 and 404), `GET /orders/reports/search`, and `orders.lookup.attempts` Micrometer counter increments. Consolidate shared H2 test properties if helpful (`src/test/resources/application-test.yaml`).

**Acceptance criteria:**
- [ ] `GET /orders/{id}` returns HTTP 200 with exact JSON fields (`id`, `customerCode`, `status`, `totalCents`, `createdAt`)
- [ ] `GET /orders/{id}` returns HTTP 404 when order does not exist
- [ ] `GET /orders/reports/search?needle=...` returns HTTP 200 with `matchingEvents`, `sampleOrderIds`, and `elapsedMs`
- [ ] `orders.lookup.attempts` counter in `MeterRegistry` increments on `GET /orders/{id}` requests

**Verification:**
- [ ] Tests pass: `./gradlew test`
- [ ] Build succeeds: `./gradlew check`
- [ ] Git commit: atomic commit for Task 5 after green test run

**Dependencies:** Task 4

**Files likely touched:**
- `src/test/kotlin/com/example/test/demo/DemoApplicationTests.kt`
- `src/test/resources/application-test.yaml` (optional, if shared across tests)

**Estimated scope:** S (1–2 files)

---

## Task 6: Cleanup legacy SQL scripts and `spring.sql.init` configuration

**Description:** Now that the entire Hibernate/JPA migration and integration test suite are complete and green, delete all four legacy SQL files (`src/main/resources/schema.sql`, `src/main/resources/data.sql`, `src/test/resources/schema-h2.sql`, `src/test/resources/data-h2.sql`), remove the obsolete `spring.sql.init` block from `application.yaml` (and any `spring.sql.init.mode` test overrides), and re-verify the full test suite passes cleanly with zero reliance on legacy SQL.

**Acceptance criteria:**
- [ ] `src/main/resources/schema.sql`, `src/main/resources/data.sql`, `src/test/resources/schema-h2.sql`, and `src/test/resources/data-h2.sql` are deleted
- [ ] No references to `schema.sql`, `data.sql`, `schema-h2.sql`, `data-h2.sql`, or `spring.sql.init` remain in `src/`
- [ ] `./gradlew check` passes cleanly using only Flyway migrations and JPA/Hibernate

**Verification:**
- [ ] Tests pass: `./gradlew test`
- [ ] Build succeeds: `./gradlew check`
- [ ] Manual check: grep confirms zero references to legacy SQL scripts or `spring.sql.init` in `src/`
- [ ] Git commit: atomic commit for Task 6 after green test run

**Dependencies:** Task 5

**Files likely touched:**
- `src/main/resources/application.yaml`
- `src/test/kotlin/com/example/test/demo/DemoApplicationTests.kt` (or `application-test.yaml`, if `spring.sql.init.mode` override was present)
- Deleted: `src/main/resources/schema.sql`, `src/main/resources/data.sql`, `src/test/resources/schema-h2.sql`, `src/test/resources/data-h2.sql`

**Estimated scope:** S

---

## Task 7: Live PostgreSQL 16 verification, load test (`p99 <= 500ms`), and spec closure

**Description:** Start a fresh Docker Postgres instance (`max_connections=15`), boot the app via `./gradlew bootRun`, verify Flyway V1 and V2 applied cleanly (`flyway_schema_history`, 500 orders, 20,000 events), smoke-test endpoints and `/actuator/prometheus`, run `python3 load/orders-lookup.py`, and confirm all `PLATFORM_RULES.md` budgets pass. Mark `spec/SPEC-jpa-hibernate-migration.md` as `implemented` (and clean up any temporary load JSON).

**Acceptance criteria:**
- [ ] `SHOW max_connections;` returns `15` (`ops/docker-compose.yml` unchanged)
- [ ] `flyway_schema_history` shows V1 and V2 applied with `success = true`
- [ ] `GET /orders/1` and `GET /orders/reports/search?needle=event-1` return valid 200 JSON responses; `/actuator/prometheus` exposes `orders_lookup_attempts_total`
- [ ] `python3 load/orders-lookup.py` exits 0 with `p99 <= 500ms` and `error_rate <= 1%`
- [ ] `spec/SPEC-jpa-hibernate-migration.md` updated to `Status: implemented` and no generated load JSON left untracked/committed

**Verification:**
- [ ] Tests pass: `./gradlew test`
- [ ] Manual check: Postgres `psql` queries + `curl` smoke checks + `python3 load/orders-lookup.py` exit 0
- [ ] Git commit: commit spec/task status closure if modified

**Dependencies:** Task 6

**Files likely touched:**
- `spec/SPEC-jpa-hibernate-migration.md`
- `tasks/plan-jpa-hibernate-migration.md`
- `tasks/todo-jpa-hibernate-migration.md`

**Estimated scope:** S

---

## Checkpoint 3: Complete

- [ ] All 7 Success Criteria in `spec/SPEC-jpa-hibernate-migration.md` verified
- [ ] `./gradlew test` exits 0 without Docker (with all legacy SQL scripts removed)
- [ ] Live Postgres load gate PASS (`p99 <= 500ms`, `error_rate <= 1%`, `max_connections=15`)
- [ ] Clean git history with 1 atomic commit per task
