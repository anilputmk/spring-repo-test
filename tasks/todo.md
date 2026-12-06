# Tasks: Dawn Input-1 Brownfield Prep (Cycle A)

Source plan: `tasks/plan.md`  
Source spec: `spec/SPEC-input1-prep.md`  
Status: **proposed — awaiting human approval**  
Do not start implementation until this list is approved.

---

## Task 1: Initialize local git and commit current WIP tree

**Description:** Turn the workspace into a git repo and snapshot everything currently on disk (including known-broken compile) so prep is recoverable. No remote.

**Acceptance criteria:**
- [ ] `git rev-parse --is-inside-work-tree` succeeds
- [ ] At least one commit exists containing the current brownfield + spec/tasks docs
- [ ] No remote configured unless you later ask

**Verification:**
- [ ] Manual: `git status` clean (or only intentional untracked)
- [ ] Manual: `git log -1 --oneline` shows the WIP commit

**Dependencies:** None (requires your explicit approval to run `git init` / commit)

**Files likely touched:**
- `.git/` (new)
- possibly `.gitignore` only if a clear gap exists

**Estimated scope:** S

---

## Task 2: Fix `spring-retry` dependency resolution and compile

**Description:** Unblock `:compileKotlin`. Failure was `Could not find org.springframework.retry:spring-retry:.` (empty version). Pin a resolvable version (or BOM-managed coordinate) without changing retry *behavior* in application code.

**Acceptance criteria:**
- [ ] `./gradlew compileKotlin` succeeds
- [ ] Planted retry settings in `application.yaml` / `OrderRepository` unchanged

**Verification:**
- [ ] Build: `./gradlew compileKotlin`
- [ ] Manual: diff shows no retry-policy “fix”

**Dependencies:** Task 1

**Files likely touched:**
- `build.gradle.kts`

**Estimated scope:** XS–S

---

## Task 3: Make `./gradlew test` pass without changing the planted bug

**Description:** Repair test classpath / H2 context setup until unit tests are green. Do not weaken or remove the load-only failure mode.

**Acceptance criteria:**
- [ ] `./gradlew test` exits 0
- [ ] No production change that removes `@Retryable` amplification or raises pool/`max_connections`

**Verification:**
- [ ] Tests pass: `./gradlew test`
- [ ] Manual: spot-check `OrderRepository` retry annotations still present

**Dependencies:** Task 2

**Files likely touched:**
- `src/test/kotlin/.../DemoApplicationTests.kt`
- `src/test/resources/*` (only if required)
- `build.gradle.kts` (only if test deps still wrong)

**Estimated scope:** S–M

---

## Checkpoint: Foundation

- [ ] Git repo with ≥1 commit
- [ ] `./gradlew test` exits 0
- [ ] Human review before Phase 2

---

## Task 4: Ensure Postgres is healthy with `max_connections=15`

**Description:** Start (or reuse) compose Postgres; wait until accepting connections; confirm hard cap.

**Acceptance criteria:**
- [ ] `docker compose -f ops/docker-compose.yml ps` shows postgres healthy/running
- [ ] `SHOW max_connections;` returns `15`
- [ ] `ops/docker-compose.yml` command cap unchanged

**Verification:**
- [ ] Manual: compose up + `psql` show command

**Dependencies:** Task 3 (can theoretically run earlier, but ordered after foundation per plan)

**Files likely touched:**
- none expected (ops file only if healthcheck addition is needed — ask first)

**Estimated scope:** S

---

## Task 5: Boot the app and smoke-test `GET /orders/1`

**Description:** Run the service against Docker Postgres; confirm a single-request happy path works when idle.

**Acceptance criteria:**
- [ ] `./gradlew bootRun` stays up
- [ ] `curl`/`http` to `http://127.0.0.1:8080/orders/1` returns 200 JSON

**Verification:**
- [ ] Manual check: smoke response body has order fields
- [ ] Manual: app log shows no fatal datasource errors on startup

**Dependencies:** Task 4

**Files likely touched:**
- none expected (config only if datasource URL blocks boot — ask before changing)

**Estimated scope:** S

---

## Task 6: Run load script; capture failing `load/results-before.json`

**Description:** Execute `python3 load/orders-lookup.py --out load/results-before.json` against the running app. Input 1 is proven only when this **fails** the p99 budget.

**Acceptance criteria:**
- [ ] Script exit code is non-zero
- [ ] `load/results-before.json` exists with `latency_ms.p99` **> 500**
- [ ] `max_connections` still 15 after the run

**Verification:**
- [ ] Manual: inspect JSON `pass: false` and p99 value
- [ ] Manual: re-check `SHOW max_connections;`

**Dependencies:** Task 5

**Files likely touched:**
- `load/results-before.json` (generated)
- `load/orders-lookup.py` **only if** load cannot reproduce on this machine (VU/duration knobs only — ask first)

**Estimated scope:** S–M

---

## Checkpoint: Input-1 proven

- [ ] p99 miss documented in `load/results-before.json`
- [ ] Hard cap still 15
- [ ] Human review before freeze commit

---

## Task 7: Commit proven flawed baseline as Input 1 snapshot

**Description:** Create a clear local commit marking Input 1 ready (flawed + proven). Still no remote. Still no fix.

**Acceptance criteria:**
- [ ] New commit includes proven tree + `load/results-before.json` (if you want results tracked) + any allowed load-script knobs
- [ ] Working tree clean for tracked files
- [ ] No fix to retry/pool/`max_connections` in that commit

**Verification:**
- [ ] Manual: `git log -2 --oneline`
- [ ] Manual: `git show --stat` reviewed with you before/at commit time

**Dependencies:** Task 6 + checkpoint approval

**Files likely touched:**
- git commit only (content already on disk)

**Estimated scope:** S

---

## Checkpoint: Cycle A complete

- [ ] All success criteria in `spec/SPEC-input1-prep.md` met
- [ ] Stop — do not start Cycle C (fix) without a new approved plan

---

## Deferred (do not execute under this todo)

- [ ] Cycle B: Studio idea field polish using real baseline numbers
- [ ] Cycle C: Diagnose + fix p99 on camera / post-approval
- [ ] Cycle D: Chain Task 2 (idempotency) / Task 3 (CI gate)
