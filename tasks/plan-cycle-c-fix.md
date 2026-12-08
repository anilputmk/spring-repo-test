# Implementation Plan: Cycle C — Diagnose & fix Orders p99

Source: `spec/SPEC.md`, `spec/dawn-idea-chain.md`, `spec/STUDIO-RESUBMIT.md`  
Status: **fix present as uncommitted local changes** (not committed; you verify load)  
Prior cycle: `tasks/plan.md` (Cycle A Input-1 prep — done)  
**Locked fix decision:** remove `@Retryable` and `pg_sleep` from the hot path entirely (not “tune attempts”).

## Overview

On the flawed brownfield, prove which of three latency causes is real under `max_connections=15`, apply a fix that does **not** raise Postgres connections or enlarge the Hikari pool past the cap, and re-run the same load script until p99 ≤ 500 ms and error rate ≤ 1%.

## Answers baked into this plan

### Why `/orders/reports/search` exists

It is a **red herring for diagnosis**, not part of the load path. `load/orders-lookup.py` only hits `GET /orders/{id}`. The report endpoint runs an unindexed `LIKE` on `order_events` so that during recording you can run `EXPLAIN`, see it looks “slow,” and still learn it is **not** what the load script is stressing. Keeping it makes the “slow query” candidate falsifiable.

### What the three candidates are, and what we will / won’t change

| # | Candidate | What you’d check | Valid fix under goal? |
|---|---|---|---|
| A | Hikari pool too small | Pool size vs waiters | **No** — do not raise `maximum-pool-size` past headroom / do not raise `max_connections` |
| B | Slow primary SQL | `EXPLAIN` on `WHERE id = ?` | **No** as primary fix — PK lookup should be cheap; don’t “fix” load by indexing the unused report path |
| C | Retry amplification under pool wait | Attempts ≫ requests; broad `@Retryable` + acquire timeouts | **Yes — locked fix** — delete `@Retryable` on `findById` and delete planted `pg_sleep` entirely; fail fast. Do not keep a smaller retry count. |

So: we are **not** increasing retry or the connection pool. We **remove** retry and the artificial hold. Cap stays 15.

## Architecture decisions

1. Diagnosis before edit: baseline load red → metrics/EXPLAIN/attempt counts → pick C with evidence.
2. **Fix scope (approved direction):** strip `@Retryable` from `OrderRepository.findById` completely; remove `pg_sleep` call completely; drop unused `orders.retry` yaml (and retry-only imports) if nothing else needs them. No Docker `max_connections` change. No pool enlarge as the solution. No “retry=2” compromise unless a later load run proves we need it (out of scope for this plan).
3. Same gate: `python3 load/orders-lookup.py` → `load/results-after.json` must pass.
4. Leave `/orders/reports/search` in place (still useful as ruled-out evidence in the handover note).

## Dependency graph

```
Confirm baseline still red
        │
        ▼
Rule out A (pool enlarge banned) + B (EXPLAIN on hot path)
        │
        ▼
Confirm C (retry + hold amplifying wait)
        │
        ▼
Apply fix (delete @Retryable + pg_sleep)
        │
        ▼
./gradlew test → bootRun → load PASS → results-after.json
```

## Task list (summary)

See `tasks/todo-cycle-c-fix.md` for full acceptance criteria.

1. Re-baseline load (document still red)
2. Diagnose: EXPLAIN + metrics + attempt vs request (rule out A/B)
3. Implement fix for candidate C only
4. Verify unit tests + load PASS + max_connections still 15
5. Write short handover note + commit locally if you ask

## Risks

| Risk | Mitigation |
|---|---|
| Leave either retry or `pg_sleep` behind → still red | Both removed in the same fix task; verify with load |
| Someone “fixes” by raising pool | Blocked by stakeholder rule; call out in diagnosis note |
| Load still fails after retry fix | Re-check Tomcat threads / leftover config; do not raise max_connections |

## Open questions for you

1. Approve this Cycle C plan (including full removal of `@Retryable` + `pg_sleep`) before any code?
2. On camera vs fix now offline — same task list either way?
3. Keep `/reports/search` after the fix (recommended) or delete it?
