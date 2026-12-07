# Studio resubmit — Goal + Expertise (addresses “not complex enough”)

Use these fields when you update the idea. They match the built Input 1
(`load/results-before.json`: p99 ≈ 2435 ms under 40 VUs / 45 s; `max_connections=15`).

---

## Goal (paste)

As the on-call backend engineer for the warehouse Orders API, take the inherited Spring Boot (Kotlin) service in Input 1 that already boots and whose unit tests stay green, but whose checked-in load profile (`load/orders-lookup.py`, 40 VUs, 45 s, `GET /orders/{id}`) misses the platform p99 ≤ **500 ms** gate (baseline p99 ≈ **2435 ms**, error rate ≈ **30%** in `load/results-before.json`) while Postgres is hard-capped at **`max_connections=15`**. On camera I will (1) reproduce the red load run, (2) build and time three named candidate explanations under that hard cap — Hikari pool undersizing, a slow primary SQL plan, and retry amplification when acquire timeouts are retried — using Hikari/Actuator metrics, `EXPLAIN (ANALYZE, BUFFERS)`, and attempt counters, (3) choose the candidate the evidence supports without raising `max_connections` or “fixing” by lowering VUs, (4) implement that change in the live local service, and (5) re-run the **same** load script to prove p99 ≤ 500 ms and error rate ≤ 1%, then hand over Output 1 (fixed tree), `docs/DIAGNOSIS.md`, and `load/results-after.json`. Stakeholder: platform lead who rejects PRs that only raise DB or pool limits (`docs/PLATFORM_RULES.md`).

---

## Expertise (paste — What / Why / Novice)

**What:**  
This is not “find a slow API and make it faster.” The inherited service fails **quietly under concurrency**: `./gradlew test` is green and a single `GET /orders/1` is fast, but p99 blows the 500 ms budget only under the scripted load. I must separate three look-alike causes on a **live** local stack bound by a hard Postgres connection ceiling (`max_connections=15` in Docker — immutable for this task): (A) Hikari pool “too small,” (B) a bad plan on the primary lookup, (C) aggressive `@Retryable` on acquire/query failures that multiplies waiters when the pool is saturated. Each candidate is **built and timed** against the same load profile and numeric gate before I change production code.

**Why:**  
Under a hard connection budget, the tempting fix (raise `maximum-pool-size` or `max_connections`) is banned by platform rules and would starve admin connections or simply fail. Retries that look resilient in quiet tests become a retry storm when `connection-timeout` fires: each timed-out waiter retries and deepens the queue, so p99 and error rate explode without a loud single-request failure. A second endpoint (`/orders/reports/search`) with an unindexed `LIKE` is present so a novice can waste the session on `EXPLAIN` of the wrong path. Choosing correctly requires reading pool acquire wait vs query time vs attempt-count amplification, then applying a policy fix (retry scope/budget/fail-fast) that keeps the cap and still meets p99 ≤ 500 ms and error rate ≤ 1% on the **identical** load script.

**Novice:**  
A less experienced engineer will treat this as a basic latency tune: enlarge the Hikari pool past remaining headroom, ask to raise `max_connections`, add an index on an already-PK `orders.id` lookup, or strip all retries. That may green a casual curl or briefly change timings while violating platform rules, masking the quiet load-only failure, or regressing real transient handling. I keep `max_connections=15`, rule candidates out with timed evidence, fix the winning cause in code/config, and prove the gate with before/after load JSON.

**Judgment calls I will make on camera (named options):**  
1. Raise Hikari/`max_connections` (ruled out by hard limit) vs keep pool under the cap and remove waiter amplification.  
2. Rewrite/index the primary lookup vs show via `EXPLAIN (ANALYZE, BUFFERS)` that the hot path is already a cheap PK hit and the report query is a red herring for this profile.  
3. Keep broad multi-attempt `@Retryable` on the repository vs collapse to fail-fast / narrow transient retries so load no longer multiplies queue depth — then verify with the same 40 VU script.

---

## Why the old goal failed the bar

| Submitted wording | Reviewer problem | Fix in the text above |
|---|---|---|
| “simulate latency… identify cause… fix… re-fetch” | Generic field basics | Concrete service, numeric gate, hard `max_connections=15`, quiet load-only failure |
| No competing options | Looks like routine optimize | Three candidates built and timed |
| No hard limit | Naive enlarge-pool fix looks valid | Platform rules forbid raising the cap |
| No novice trap | Expertise not demonstrated | Novice enlarges pool / indexes PK / deletes retries |

---

## Reminder for other Studio fields (keep aligned)

- **Main app:** Cursor (Grok Build)  
- **Supporting:** Docker Desktop, DataGrip/pgAdmin, terminal load script (Python; optional k6)  
- **Chain:** Start of a chain  
- **Inputs / outputs:** as previously drafted (Input 1 ZIP brownfield + Input 2 `PLATFORM_RULES.md`; Output 1 fixed ZIP + DIAGNOSIS + results-after)
