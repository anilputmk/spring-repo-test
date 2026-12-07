# Spec: Dawn Input-1 Brownfield Prep — V1

Status: **implemented** (Cycle A complete — flawed baseline proven)  
Related: `spec/SPEC.md` (original demo vision), `spec/dawn-idea-chain.md` (Studio idea chain)

## Objective

Prepare **Input 1** for Dawn Task 1: a **flawed but runnable** Orders API repo that already misses p99 under a scripted load test, plus local git history so files are tracked. This prep happens **before** idea approval / recording. The recording itself is diagnose-and-fix only — **no fix in this prep**.

**Who:** you (author), preparing materials for Mercor Dawn Studio.  
**Success:** `python3 load/orders-lookup.py` exits non-zero with p99 > 500 ms against a running local app + Postgres `max_connections=15`; `./gradlew test` green; git initialized with at least one commit of the flawed tree (no remote required).

## Current workspace reality (do not revert)

Unsolicited implement work already created a partial brownfield on disk (not git-tracked, not proven under load):

- Orders API Kotlin sources, JDBC + retry config, schema/data, load scripts, `docs/PLATFORM_RULES.md`, README
- `git` **not** initialized
- Docker Postgres image pulled/started once; `SHOW max_connections` raced before ready (exit 2)
- `./gradlew test` **failed** (build not verified green) — fix/compile only after this spec is approved

Nothing in this prep may delete or “clean up” that tree unless you explicitly ask.

## Tech Stack

Unchanged intent: Kotlin, Spring Boot 4, Postgres 16 Docker, Hikari, Spring Retry, Python load script (optional k6 twin).

## Commands

```bash
# Git (prep only — no remote required)
git init
git add -A
git status
git commit -m "..."   # only after you approve commit message / content

# Infra
docker compose -f ops/docker-compose.yml up -d
docker compose -f ops/docker-compose.yml exec postgres psql -U app -d orders_db -c "SHOW max_connections;"

# Build / unit tests
./gradlew test
./gradlew bootRun

# Baseline load (must FAIL for Input 1)
python3 load/orders-lookup.py --out load/results-before.json
```

## Project Structure

```
spec/                 → SPEC.md, dawn-idea-chain.md, this prep spec
ops/                  → docker-compose (hard cap)
src/main/kotlin/.../order/{api/controller,model,service,repository} → flawed Orders API by layer
src/test/...          → green unit/context tests (H2)
load/                 → orders-lookup.py (+ optional .js)
docs/PLATFORM_RULES.md
README.md
```

## Code Style

Match existing Kotlin Spring style in the tree already on disk (constructor injection, `data class` DTOs). No drive-by refactors during prep.

## Testing Strategy

| Level | Purpose in prep |
|---|---|
| `./gradlew test` | Confirms project compiles; unit tests green (H2) |
| Load script | **Proof the problem is real** — p99 misses 500 ms |
| Git commit | Versioned snapshot of Input 1; not required for Gradle to run |

**Note:** Gradle/tests/load run against **files on disk**, not against git commits. Git does not need to exist for `./gradlew test` to execute. Git **is** required for Dawn hygiene (track Input 1, diff later Output 1) and for your request to initialize/commit locally.

## Boundaries

- **Always:** Ask before each SDD phase advance; keep `max_connections=15`; leave the planted bug unfixed; run load proof before calling Input 1 ready.
- **Ask first:** `git init` / first commit; adding deps; changing p99/VU numbers; any “fix” to retry/pool behavior; creating a remote.
- **Never:** Solve the Dawn task during prep; raise `max_connections`; revert/delete the partial tree without explicit request; push to a remote unless asked.

## Success Criteria

1. Human approved this prep spec (this gate).
2. Plan + task list approved (next gates).
3. `git init` + tracked files + local commit of flawed Input 1 (no remote unless asked).
4. `./gradlew test` passes.
5. Postgres up with `max_connections=15`.
6. App boots; load script writes `load/results-before.json` with **p99 > 500** and non-zero exit.
7. No fix committed; diagnosis/fix remains for the recording.

## Out of Scope (Deferred)

- Applying the p99 fix (recording / later task).
- Task 2 idempotency / Task 3 CI gate implementation.
- Creating GitHub/Origin remote.
- Rewriting Studio idea fields beyond aligning Input 1 wording.

## Open Questions

1. Approve this **prep-only** spec (no more code until Plan/Tasks approved)?
2. After approval, first implement step = **git init + commit current tree as-is**, then fix compile/test, then load proof — OK?
3. Remote: stay local-only for now?
