# orders-api (Dawn Input 1 — flawed brownfield)

Inherited Spring Boot (Kotlin) Orders API. Unit tests pass. Under moderate load the
`GET /orders/{id}` path **misses the p99 ≤ 500 ms** budget while Postgres is hard-capped
at `max_connections=15`.

This tree is **starting material** for a Dawn diagnose-and-fix recording.
Do not treat a pre-applied fix as part of Input 1.

## Stack

- Java 21, Spring Boot 4, Kotlin
- PostgreSQL 16 (Docker) with `max_connections=15`
- Python 3 load script (`load/orders-lookup.py`) — no k6 install required

## Quick start

```bash
# 1. Database
docker compose -f ops/docker-compose.yml up -d
docker compose -f ops/docker-compose.yml exec postgres psql -U app -d orders_db -c "SHOW max_connections;"

# 2. App
./gradlew bootRun

# 3. Smoke (should be fast when idle)
curl -s http://127.0.0.1:8080/orders/1 | python3 -m json.tool

# 4. Load baseline (expected FAIL on Input 1: p99 > 500ms)
python3 load/orders-lookup.py --out load/results-before.json
# defaults: 40 VUs, 45s, p99 budget 500ms
```

## Useful paths

| Path | Role |
|---|---|
| `GET /orders/{id}` | Hot path under load |
| `GET /orders/reports/search?needle=` | Slower unindexed report (red herring) |
| `/actuator/prometheus` | Hikari + `orders.lookup.attempts` counter |
| `docs/PLATFORM_RULES.md` | Hard constraints |

## Tests

```bash
./gradlew test
```

Tests use in-memory H2 and stay green — they do not reproduce the load failure.
