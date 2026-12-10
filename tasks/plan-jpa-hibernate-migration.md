# Implementation Plan: Spring Data JPA, Hibernate & Flyway Migration

Source spec: `spec/SPEC-jpa-hibernate-migration.md`  
Related: `docs/PLATFORM_RULES.md`  
Task list: `tasks/todo-jpa-hibernate-migration.md`  
Status: **Implemented (all 7 tasks & load verification complete)**

## Overview

Incrementally migrate `orders-api` from `spring-boot-starter-data-jdbc` (`JdbcClient` + `spring.sql.init`) to **Spring Data JPA / Hibernate** with **Flyway** versioned migrations and standard `JpaRepository` interfaces. Every task is scoped to ≤5 active files and follows a strict **implement → write/run tests → compile (`./gradlew test`) → atomic git commit** cycle so the repository remains green after every commit.

## Architecture Decisions

1. **Migrate Flyway before JPA (Task 1 → Task 2):** Introducing Flyway first decouples schema versioning from ORM changes. `spring-boot-starter-data-jdbc` stays working against Flyway V1, giving an isolated green commit before Hibernate enters the classpath.
2. **Keep `JdbcClient` compiling while introducing JPA entities (Task 2):** `spring-boot-starter-data-jpa` transitively provides `spring-boot-starter-jdbc` (`JdbcClient`), so adding JPA/Hibernate + `Order` & `OrderEvent` entities + `ddl-auto: validate` compiles cleanly before refactoring repositories.
3. **Migrate `OrderEventRepository` before `OrderRepository` (Task 3 → Task 4):** Removing `countEventsMatching` from the legacy `OrderRepository` class first allows Task 4 to convert `OrderRepository` cleanly into a pure `JpaRepository<Order, Long>` interface with zero `JdbcClient` remaining.
4. **Separate Flyway seed location (`db/migration` vs `db/seed`):** `V1` DDL in `db/migration` uses portable SQL (PostgreSQL 16 & H2 compatible) so `./gradlew test` validates real migrations without Docker. Postgres-specific `V2` seed (`generate_series`, `pg_get_serial_sequence`, `::interval`) lives in `db/seed` and is loaded only in `application.yaml`, not in test config.
5. **Hibernate-safe Kotlin entities & pool discipline:** Entities are regular classes opened via `kotlin("plugin.jpa")` + `allOpen` (never `data class`). `spring.jpa.open-in-view: false` and service-layer `@Transactional(readOnly = true)` prevent holding Hikari connections during HTTP serialization under `max_connections=15`.

## Dependency Graph

```
Task 1: Flyway setup + V1 portable DDL + V2 Postgres seed (disable spring.sql.init; keep legacy SQL intact)
        │
        ▼
Task 2: Spring Data JPA / Hibernate + Kotlin JPA/allOpen + Order & OrderEvent @Entity classes
        │
        ├── [Checkpoint 1: Foundation]
        ▼
Task 3: OrderEventRepository (JpaRepository) + OrderService.slowReport migration
        │
        ▼
Task 4: OrderRepository (JpaRepository) + OrderService.findById & OrderResponse migration
        │
        ├── [Checkpoint 2: Standard JPA Repositories & Service]
        ▼
Task 5: Full @SpringBootTest + MockMvc integration tests (200/404/search/metrics)
        │
        ▼
Task 6: Cleanup legacy SQL scripts (schema.sql, data.sql, schema-h2.sql, data-h2.sql) & spring.sql.init
        │
        ▼
Task 7: Live Docker Postgres (max_connections=15) + Flyway V1/V2 + load/orders-lookup.py PASS
        │
        └── [Checkpoint 3: Complete]
```

## Task List

Detailed acceptance criteria, verification commands, and commit steps are recorded in `tasks/todo-jpa-hibernate-migration.md`.

### Phase 1: Foundation (Flyway + JPA/Hibernate Entities)
- [x] Task 1: Add Flyway migrations (`V1` schema + `V2` seed) and disable `spring.sql.init` (legacy SQL retained until cleanup)
- [x] Task 2: Switch starter to Spring Data JPA / Hibernate, configure Kotlin JPA/allOpen, and add `Order` & `OrderEvent` entities

### Checkpoint 1: Foundation
- [x] `./gradlew test` passes (Flyway V1 runs on H2 and Hibernate `ddl-auto: validate` succeeds)
- [x] Tasks 1 and 2 each landed as separate green git commits
- [x] Review before repository migration

### Phase 2: Standard Spring Data JPA Repositories & Service Layer
- [x] Task 3: Add `OrderEventRepository` (`JpaRepository`) and migrate `OrderService.slowReport` off `JdbcClient`
- [x] Task 4: Convert `OrderRepository` to `JpaRepository<Order, Long>`, move metrics/transactions to `OrderService`, and remove legacy `Order` DTO

### Checkpoint 2: Repositories & Service
- [x] Zero `JdbcClient` references remain in production code
- [x] `@DataJpaTest` passes for both repositories and `OrderResponseTest` passes
- [x] Tasks 3 and 4 each landed as separate green git commits

### Phase 3: Integration Tests, Legacy SQL Cleanup & Live Postgres Load Verification
- [x] Task 5: Add `@SpringBootTest` + MockMvc integration tests for `/orders/{id}`, `/orders/reports/search`, and `orders.lookup.attempts` metric
- [x] Task 6: Cleanup legacy SQL scripts (`schema.sql`, `data.sql`, `schema-h2.sql`, `data-h2.sql`) and remove `spring.sql.init` config
- [x] Task 7: Verify fresh Docker Postgres (`max_connections=15`), Flyway V1+V2, endpoints, and `load/orders-lookup.py` p99/error gates; mark spec implemented

### Checkpoint 3: Complete
- [x] All success criteria in `spec/SPEC-jpa-hibernate-migration.md` met
- [x] `./gradlew test` green without Docker (with all legacy SQL scripts removed)
- [x] `load/orders-lookup.py` passes against Postgres (`max_connections=15`) with p99 ≤ 500 ms and error rate ≤ 1%
- [x] Working tree clean (no generated load result JSON committed)

## Risks and Mitigations

| Risk | Impact | Mitigation |
|---|---|---|
| Spring Boot 4 modular Flyway / JPA test starter artifact or package names differ from Boot 3 | Med | Verify dependency resolution immediately in Task 1 (`spring-boot-starter-flyway`) and Task 2 (`spring-boot-starter-data-jpa-test`) via `./gradlew test` |
| Spring Boot auto-runs legacy `schema.sql`/`data.sql` on embedded H2 while they remain on disk | Med | Explicitly set `spring.sql.init.mode: never` in Task 1 until Task 6 deletes all 4 legacy SQL files and removes the `spring.sql.init` block |
| Hibernate `ddl-auto: validate` rejects `TEXT` column mapping between H2 and Postgres | High | Test `OrderEvent.payload` mapping against Flyway V1 on H2 in Task 2 (`@DataJpaTest`) and again on Postgres 16 in Task 7; adjust column/DDL definition (`columnDefinition` or `VARCHAR`/`TEXT`) if needed so both validate cleanly |
| Kotlin final classes break Hibernate `@ManyToOne(fetch = FetchType.LAZY)` proxies | Med | Configure `kotlin("plugin.jpa")` and `allOpen` (`jakarta.persistence.Entity`, `MappedSuperclass`, `Embeddable`) in `build.gradle.kts` in Task 2 |
| Existing Docker Postgres volume lacks `flyway_schema_history` | Low | Task 7 resets the local container volume via `docker compose -f ops/docker-compose.yml down -v` before booting |
| JPA/Hibernate overhead degrades p99 under 40 VUs with Hikari pool size 4 | High | Enforce `spring.jpa.open-in-view: false`, `@Transactional(readOnly = true)`, and ID-only projection in `OrderEventRepository`; verify with `load/orders-lookup.py` in Task 7 |

## Parallelization

Tasks 1–7 are **strictly sequential** because each builds on the prior task's schema, entities, or repository interfaces, and each produces an atomic green commit before moving to the next task.

## Open Questions

None — ready for human review and approval before starting Task 1.
