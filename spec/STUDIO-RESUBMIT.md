# Studio resubmit — paste text (no docs/ paths)

Local repo may still have markdown under `docs/` for your own use. **Do not name `docs/*.md` in the portal.** Put platform rules in the Goal / Constraints text itself.

Baseline from Input 1: p99 ≈ 2435 ms under 40 VUs / 45 s; `max_connections=15`.

---

## Goal (paste)

As the on-call backend engineer for the warehouse Orders API, take the inherited Spring Boot (Kotlin) service in Input 1 that already boots and whose unit tests stay green, but whose checked-in load profile (`load/orders-lookup.py`, 40 VUs, 45 s, `GET /orders/{id}`) misses the platform p99 ≤ 500 ms gate (baseline p99 ≈ 2435 ms, error rate ≈ 30% in `load/results-before.json`) while Postgres is hard-capped at max_connections=15 in Docker. Platform lead will reject any PR that only raises DB or pool limits. On camera I will (1) reproduce the red load run, (2) build and time three named candidate explanations under that hard cap — Hikari pool undersizing, a slow primary SQL plan, and retry amplification when acquire timeouts are retried — using Hikari/Actuator metrics, EXPLAIN (ANALYZE, BUFFERS), and attempt counters, (3) choose the candidate the evidence supports without raising max_connections or “fixing” by lowering VUs, (4) implement that change in the live local service, and (5) re-run the same load script to prove p99 ≤ 500 ms and error rate ≤ 1%, then hand over the fixed service tree plus load/results-after.json and a short note in the output zip naming what I ruled out.

---

## Expertise (paste — What / Why / Novice)

**What:**  
This is not “find a slow API and make it faster.” The inherited service fails quietly under concurrency: ./gradlew test is green and a single GET /orders/1 is fast, but p99 blows the 500 ms budget only under the scripted load. I must separate three look-alike causes on a live local stack bound by a hard Postgres connection ceiling (max_connections=15 in Docker — immutable for this task): (A) Hikari pool “too small,” (B) a bad plan on the primary lookup, (C) aggressive @Retryable on acquire/query failures that multiplies waiters when the pool is saturated. Each candidate is built and timed against the same load profile and numeric gate before I change production code.

**Why:**  
Under a hard connection budget, the tempting fix (raise maximum-pool-size or max_connections) is banned by the stakeholder and would starve admin connections or simply fail. Retries that look resilient in quiet tests become a retry storm when connection-timeout fires: each timed-out waiter retries and deepens the queue, so p99 and error rate explode without a loud single-request failure. A second endpoint (/orders/reports/search) with an unindexed LIKE is present so a novice can waste the session on EXPLAIN of the wrong path. Choosing correctly requires reading pool acquire wait vs query time vs attempt-count amplification, then applying a policy fix (retry scope/budget/fail-fast) that keeps the cap and still meets p99 ≤ 500 ms and error rate ≤ 1% on the identical load script.

**Novice:**  
A less experienced engineer will treat this as a basic latency tune: enlarge the Hikari pool past remaining headroom, ask to raise max_connections, add an index on an already-PK orders.id lookup, or strip all retries. That may green a casual curl or briefly change timings while breaking the stakeholder rule, masking the quiet load-only failure, or regressing real transient handling. I keep max_connections=15, rule candidates out with timed evidence, fix the winning cause in code/config, and prove the gate with before/after load JSON.

**Judgment calls I will make on camera (named options):**  
1. Raise Hikari/max_connections (ruled out by hard limit) vs keep pool under the cap and remove waiter amplification.  
2. Rewrite/index the primary lookup vs show via EXPLAIN (ANALYZE, BUFFERS) that the hot path is already a cheap PK hit and the report query is a red herring for this profile.  
3. Keep broad multi-attempt @Retryable on the repository vs collapse to fail-fast / narrow transient retries so load no longer multiplies queue depth — then verify with the same 40 VU script.

---

## Starting input (paste)

I am starting from a brownfield Orders API repo that I prepared before recording (self-built / synthetic service, will upload as input 1, and the Docker compose hard-cap as input 2). It is not a blank Spring project. App boots, unit tests are green, single curl to GET /orders/1 looks fine, but under the checked-in load script p99 is already failing (~2435 ms vs 500 ms budget) with Postgres max_connections fixed at 15. That is the right start because the bug is already there and quiet — recording is only for diagnosing which of the three causes it is, fixing under that hard limit, and proving with the same load run. I am not building the broken service on camera.

---

## Chain vision (paste)

After this, next task can take the fixed service and look at duplicate side-effects if retries still hit a slow payment/timeout path. Another follow-up can turn the same p99 check into a CI release gate so PRs fail when latency comes back. Later we can also add a second environment or tighten the load profile once the first gate is stable.

---

## Inputs / outputs (portal rows — no docs/ files)

| Number | File type | Description |
|---|---|---|
| Input 1 | ZIP | Flawed Orders API repo: Spring Boot Kotlin service, Docker Postgres with max_connections=15, load/orders-lookup.py, load/results-before.json showing p99 miss, green unit tests, planted load-only failure. |
| Output 1 | ZIP | Same repo after the fix: max_connections still 15, load/results-after.json with p99 ≤ 500 ms and error rate ≤ 1%, plus a short diagnosis note inside the zip (not a separate docs/ upload). |

(Optional second input if the form wants two rows: Input 2 = `ops/docker-compose.yml` alone as the hard-cap config. Prefer keeping rules in Goal/Constraints text.)

---

## Workflow 1 of 4: Phases (paste)

1. Bring the inherited service up and show the problem is real. Start Postgres from ops/docker-compose.yml, check SHOW max_connections is still 15, run the app, hit GET /orders/1 once (that should be fine), then run python3 load/orders-lookup.py. I expect a fail against the 500 ms p99 budget — same ballpark as load/results-before.json already in the zip. Also note that ./gradlew test is green so this isn’t something unit tests catch.

2. Split the three guesses using what phase 1 produced. With the red load numbers in hand I check Hikari/Actuator for acquire waits, run EXPLAIN (ANALYZE, BUFFERS) on the primary orders lookup, and look at retry attempt counts vs request counts while load is running. I also peek at /orders/reports/search so I don’t get pulled into the slow report path by mistake — that endpoint isn’t what the load script hits.

3. Decide under the stakeholder rules. Phase 2 should leave me with enough evidence to pick one cause. Raising max_connections or just making the pool huge is already off the table. I write down which option I’m taking and why the other two don’t fit the timings.

4. Change the code/config for that decision only. Edits land in the retry / acquire path (and related yaml if needed). I don’t touch the Docker max_connections=15 line.

5. Prove it and package the handover. Re-run the same load script, save load/results-after.json, confirm p99 ≤ 500 ms and errors ≤ 1%, re-check max_connections is still 15, add a short note in the output zip about what I ruled out, and export the fixed tree as Output 1.

---

## Workflow 2 of 4: Rising complexity (paste)

Phase 1 is mostly setup and a blunt metric: either the load gate fails or it doesn’t. Phase 2 is where it gets messy — three causes look similar if you only stare at wall-clock latency, and the slow report endpoint is sitting there as a distraction. Phase 3 is the hard part: the obvious “fix” (bigger pool / higher max_connections) is off the table, so I have to pick a smaller change that actually matches the evidence. Phase 4 is a narrow edit, but it has to be the right edit or phase 5 stays red. Phase 5 ties it back to the stakeholder gate with before/after numbers, not vibes.

---

## Workflow 3 of 4: Constraints and decisions (paste)

Constraints I’m stuck with:
- Postgres max_connections=15 in Docker — not allowed to raise it for this task.
- Keep Hikari under that ceiling so psql/admin still has room.
- Same load script and same budgets: p99 ≤ 500 ms, error rate ≤ 1%. No cheating by dropping VUs or deleting the assert.
- Order JSON for existing IDs has to stay the same.
- Platform lead rejects “we raised the DB limit” as a solution.

Decisions those force:
- Whether the bottleneck is pool sizing, the primary SQL plan, or retries piling on during acquire timeouts — I time all three before I touch a fix.
- If pool pressure shows up, do I enlarge the pool (blocked / wrong under the cap) or stop amplifying waiters via retry policy.
- Whether to chase /orders/reports/search with indexes — only if EXPLAIN says the hot path is actually that query (the load script doesn’t call it).
- How aggressive retries are allowed to stay after the fix so we don’t throw away real transient handling just to green the load run.

---

## Workflow 4 of 4: Changes to your files (paste)

Input 1 is the flawed repo zip. I’m not rewriting it from scratch — I’m patching the live tree and exporting that as Output 1.

Expect material changes roughly like:
- OrderRepository / retry annotations (and maybe related Spring Retry config): stop the broad multi-attempt retry behavior that’s multiplying load under pool wait. Exact edit depends on what phase 2 shows, but this is the main code touch.
- src/main/resources/application.yaml: only if acquire/retry settings need to match the decision (not a silent raise of max_connections).
- ops/docker-compose.yml: no change to max_connections=15.
- New load/results-after.json: post-fix load run. Keep load/results-before.json as the baseline that was already in the input.
- README.md: short note on how to re-run before/after.
- A short diagnosis note bundled inside Output 1 (what I measured, what I threw out, what I shipped) — not a separate portal file under docs/.
