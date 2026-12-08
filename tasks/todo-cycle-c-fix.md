# Tasks: Cycle C — Diagnose & fix Orders p99

Source plan: `tasks/plan-cycle-c-fix.md`  
Status: **fix applied locally (uncommitted)** — you run load before/after via stash  
Code changed; not committed; tests/load not run by agent.

---

## Task 1: Re-confirm baseline is still red

**Description:** With Postgres + app running, re-run the same load script and confirm p99 still misses 500 ms (same profile as Input 1).

**Acceptance criteria:**
- [ ] `python3 load/orders-lookup.py` exits non-zero
- [ ] p99 > 500 ms (or refresh `load/results-before.json` if you want a fresh baseline)

**Verification:**
- [ ] Manual: inspect JSON `pass: false`
- [ ] `SHOW max_connections` still 15

**Dependencies:** None  
**Files:** `load/results-before.json` (optional refresh)  
**Scope:** S

---

## Task 2: Diagnose — rule out pool enlarge and slow primary query

**Description:** Gather evidence for candidates A and B without changing code. Confirm hot-path SQL is a cheap PK lookup; note that `/orders/reports/search` is unused by the load script (red herring). Confirm platform rule blocks raising pool / `max_connections`.

**Acceptance criteria:**
- [ ] `EXPLAIN (ANALYZE, BUFFERS)` on `SELECT … FROM orders WHERE id = ?` shows index/PK access (not the failure mode)
- [ ] Noted: load script never calls `/orders/reports/search`
- [ ] Noted: raising `maximum-pool-size` / `max_connections` is out of scope for the fix

**Verification:**
- [ ] Manual: save EXPLAIN output in notes (or paste into handover later)
- [ ] Manual: one curl to `/orders/reports/search` optional — only to show it exists and is separate

**Dependencies:** Task 1  
**Files:** none (read-only)  
**Scope:** S

---

## Task 3: Diagnose — confirm retry amplification (candidate C)

**Description:** Under load (or short burst), compare `orders.lookup.attempts` (or logs) to request count; inspect `@Retryable(maxAttempts≈8)` + `RuntimeException` + `pg_sleep(0.2)` hold on `findById`. Conclude C is the cause to fix.

**Acceptance criteria:**
- [ ] Evidence that attempts and/or acquire failures spike under the 40 VU profile
- [ ] Written decision: fix = stop amplifying waiters (not enlarge pool)

**Verification:**
- [ ] Manual: Actuator/Prometheus or counter check during/after a short load
- [ ] Manual: code review of `OrderRepository.findById` retry + sleep

**Dependencies:** Task 2  
**Files:** none (read-only)  
**Scope:** S

---

## Checkpoint: Diagnosis

- [ ] A and B ruled out with evidence
- [ ] C chosen as fix target
- [ ] Human OK to implement

---

## Task 4: Apply fix for candidate C — delete `@Retryable` and `pg_sleep`

**Description:** On the hot path, remove `@Retryable` entirely (not reduce attempts) and remove the planted `pg_sleep` call entirely. Clean up unused `orders.retry` in `application.yaml` and unused retry imports/`@EnableRetry` only if nothing else needs them. Do **not** change `ops/docker-compose.yml` `max_connections`. Do **not** raise Hikari pool as the fix. Leave `/orders/reports/search` unless you approve deleting it.

**Acceptance criteria:**
- [x] No `@Retryable` on `findById` (and no replacement retry wrapper on that path)
- [x] No `pg_sleep` (or equivalent artificial hold) on the lookup hot path
- [x] `max_connections=15` unchanged; pool not raised as the fix

**Verification:**
- [ ] Build / load: **you** run in terminal (agent did not)
- [x] Diff: no Docker cap change; retry + pg_sleep removed

**Dependencies:** Checkpoint Diagnosis  
**Files:** `OrderRepository.kt`, likely `application.yaml`, maybe `DemoApplication.kt` if `@EnableRetry` becomes unused  
**Scope:** S–M

---

## Task 5: Re-run app + load; prove p99 fixed

**Description:** Restart app, run the **same** load script, write `load/results-after.json`.

**Acceptance criteria:**
- [ ] Script exit 0
- [ ] p99 ≤ 500 ms, error rate ≤ 1%
- [ ] `max_connections` still 15

**Verification:**
- [ ] Manual: compare before vs after JSON
- [ ] Smoke: `GET /orders/1` still 200

**Dependencies:** Task 4  
**Files:** `load/results-after.json`  
**Scope:** S

---

## Task 6: Handover note + optional local commit

**Description:** Short note (in repo root or inside output zip later — not required as `docs/*.md` for Studio) listing three candidates, what was ruled out, what changed. Commit only if you ask.

**Acceptance criteria:**
- [ ] Note exists with A/B/C and before/after p99 numbers
- [ ] Working tree ready for Output 1 packaging

**Verification:**
- [ ] Manual: note readable in ≤1 page

**Dependencies:** Task 5  
**Files:** e.g. `DIAGNOSIS.txt` or README section — **ask you before adding**  
**Scope:** S

---

## Checkpoint: Cycle C complete

- [ ] Load PASS on same profile
- [ ] Cap still 15
- [ ] No pool-enlarge “fix”
- [ ] Stop — Task 2/3 chain not in this plan
