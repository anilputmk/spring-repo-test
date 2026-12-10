# Implementation Plan: Dawn Input-1 Brownfield Prep

Source spec: `spec/SPEC-input1-prep.md`  
Related (out of this cycle): `spec/SPEC.md`, `spec/dawn-idea-chain.md`  
Status: **Cycle A implemented** (Input-1 baseline frozen on `main` @ `c152ef4`)

## Overview

Finish preparing **Input 1**: a flawed Spring Kotlin Orders API that compiles, has local git history, runs against Postgres with `max_connections=15`, and **fails** the p99 ≤ 500 ms load gate. Do **not** apply the latency fix. Broader Dawn chain work (recording fix, Task 2/3) is indexed below as later cycles only.

## Scope of this plan vs “everything”

| Cycle | When | In this plan? |
|---|---|---|
| **A. Input-1 prep** | Before Studio approval / recording | **Yes — detailed tasks** |
| **B. Studio idea text polish** | After baseline proof exists | Index only |
| **C. Dawn Task 1 recording work** (diagnose + fix) | After idea / your approval | See `tasks/plan-cycle-c-fix.md` + `tasks/todo-cycle-c-fix.md` |
| **D. Chain Task 2 / Task 3** | After Task 1 output | Deferred — separate plans later |

## Architecture Decisions

1. **Snapshot before repair:** `git init` + commit the current on-disk tree first so nothing is lost, then fix compile. Rationale: prep already has untracked WIP; a commit is the recovery point.
2. **Keep the planted bug:** Fix only build/runtime blockers (`spring-retry` version, Docker readiness). Do not change retry policy, pool size, or `max_connections` to make load “pass.”
3. **Python load script is the gate:** `load/orders-lookup.py` is the required proof; k6 script stays optional twin.
4. **Local git only:** No remote until you ask.
5. **H2 for unit tests / Postgres for load:** Context tests stay green without Docker; p99 proof requires Docker Postgres.

## Dependency graph

```
git init + WIP commit
        │
        ▼
fix spring-retry version / compile
        │
        ▼
./gradlew test green
        │
        ▼
Postgres up + max_connections=15
        │
        ▼
bootRun + smoke GET /orders/1
        │
        ▼
load script FAIL (p99 > 500) → results-before.json
        │
        ▼
Input-1 baseline commit (flawed, proven)
```

## Task List (Cycle A)

### Phase 1: Foundation (git + build)

- [x] Task 1: Initialize local git and commit current WIP tree
- [x] Task 2: Fix `spring-retry` dependency resolution and compile
- [x] Task 3: Make `./gradlew test` pass without changing the planted bug

### Checkpoint: Foundation
- [x] Repo is a git repo with ≥1 commit
- [x] `./gradlew test` exits 0
- [x] Human review before infra/load

### Phase 2: Runtime baseline (infra + load proof)

- [x] Task 4: Ensure Postgres is healthy with `max_connections=15`
- [x] Task 5: Boot the app and smoke-test `GET /orders/1`
- [x] Task 6: Run load script; capture failing `load/results-before.json`

### Checkpoint: Input-1 proven
- [x] Load exit code ≠ 0 and p99 > 500 ms documented
- [x] `max_connections` still 15
- [x] Human review before final baseline commit

### Phase 3: Freeze Input 1

- [x] Task 7: Commit proven flawed baseline as Input 1 snapshot

### Checkpoint: Cycle A complete
- [x] All `SPEC-input1-prep.md` success criteria met (except Studio upload if separate)
- [x] Ready for Cycle B (idea polish) or stop

## Later cycles (index only — new plan when starting)

### Cycle B — Studio fields
Align `spec/dawn-idea-chain.md` Input/Output file lists with proven paths and attach baseline numbers from `results-before.json`.

### Cycle C — Dawn Task 1 (recording)
Diagnose among pool / slow query / retry storm; fix without raising `max_connections`; re-run same load script to PASS. **Separate plan after idea approval.**

### Cycle D — Chain Tasks 2–3
Idempotency under burst; CI load gate. **Separate plans; start from prior final output.**

## Risks and Mitigations

| Risk | Impact | Mitigation |
|---|---|---|
| Load does not miss p99 on this MacBook | High | Tune VUs/duration/timeouts only enough to reproduce; never “fix” retries/pool to pass; record final numbers in results JSON |
| Docker daemon flaky / not running | Med | Explicit wait-for-healthy before `psql`; document `open -a Docker` |
| Accidental fix while chasing compile errors | High | Task boundaries: only `build.gradle.kts` (+ minimal test config) in Task 2–3; leave `OrderRepository` retry alone |
| Spring Boot 4 / starter test artifact names wrong | Med | Fix compile errors one at a time; keep changes ≤5 files per task |
| Committing secrets | Low | Review `git status` before commits; no real credentials (compose uses synthetic `app`/`app`) |

## Parallelization

All Cycle A tasks are **sequential** (each needs the previous). No parallel agents for this prep.

## Open Questions

1. ~~Confirm Cycle A only for the next implement pass (not C/D yet).~~ → Done; C/D deferred.
2. ~~Confirm WIP-commit-then-fix order (Task 1 before Task 2).~~ → Done.
3. ~~If load is too fast/slow, adjust load VUs/duration only?~~ → Strengthened plant (pool/sleep/VUs) to get stable red baseline; fix still deferred.
