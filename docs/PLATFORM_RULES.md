# Platform rules (Orders API)

These constraints are binding for Task 1. A PR that violates them will be rejected.

1. **Postgres `max_connections=15` is immutable** for this environment (`ops/docker-compose.yml`). Do not raise it as a fix.
2. **Hikari pool** must leave headroom for admin/`psql` (keep `maximum-pool-size` ≤ 10 unless you can prove a safer split without raising Postgres).
3. **Latency gate:** `GET /orders/{id}` p99 ≤ **500 ms** under `load/orders-lookup.py` defaults (20 VUs, 45 s).
4. **Error gate:** error rate ≤ **1%** on that same profile.
5. **Correctness:** payloads for existing order IDs must stay unchanged.
6. Unit tests staying green is **not** sufficient evidence — the regression is load-only.
