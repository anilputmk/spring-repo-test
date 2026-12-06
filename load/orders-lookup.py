#!/usr/bin/env python3
"""
Orders lookup load profile (Input-1 baseline).

Budget (PLATFORM_RULES): p99 <= 500ms, error rate <= 1%.
This script exits 1 when the inherited service misses the budget.
"""

from __future__ import annotations

import argparse
import concurrent.futures
import json
import random
import statistics
import sys
import time
import urllib.error
import urllib.request
from dataclasses import dataclass


@dataclass
class Sample:
    ok: bool
    latency_ms: float
    status: int | None


def one_request(base_url: str, order_id: int, timeout_s: float) -> Sample:
    url = f"{base_url.rstrip('/')}/orders/{order_id}"
    started = time.perf_counter()
    try:
        with urllib.request.urlopen(url, timeout=timeout_s) as resp:
            resp.read()
            latency = (time.perf_counter() - started) * 1000.0
            return Sample(ok=200 <= resp.status < 300, latency_ms=latency, status=resp.status)
    except urllib.error.HTTPError as exc:
        latency = (time.perf_counter() - started) * 1000.0
        return Sample(ok=False, latency_ms=latency, status=exc.code)
    except Exception:
        latency = (time.perf_counter() - started) * 1000.0
        return Sample(ok=False, latency_ms=latency, status=None)


def percentile(sorted_values: list[float], p: float) -> float:
    if not sorted_values:
        return float("nan")
    if len(sorted_values) == 1:
        return sorted_values[0]
    k = (len(sorted_values) - 1) * (p / 100.0)
    f = int(k)
    c = min(f + 1, len(sorted_values) - 1)
    if f == c:
        return sorted_values[f]
    return sorted_values[f] + (sorted_values[c] - sorted_values[f]) * (k - f)


def main() -> int:
    parser = argparse.ArgumentParser(description="Load-test GET /orders/{id} and check p99 budget")
    parser.add_argument("--base-url", default="http://127.0.0.1:8080")
    parser.add_argument("--vus", type=int, default=40, help="concurrent workers")
    parser.add_argument("--duration-sec", type=int, default=45)
    parser.add_argument("--max-order-id", type=int, default=500)
    parser.add_argument("--p99-budget-ms", type=float, default=500.0)
    parser.add_argument("--error-budget", type=float, default=0.01)
    parser.add_argument("--timeout-sec", type=float, default=5.0)
    parser.add_argument("--out", default="load/results-before.json")
    args = parser.parse_args()

    deadline = time.time() + args.duration_sec
    samples: list[Sample] = []
    lock_samples: list[Sample] = samples

    def worker() -> None:
        while time.time() < deadline:
            order_id = random.randint(1, args.max_order_id)
            sample = one_request(args.base_url, order_id, args.timeout_sec)
            lock_samples.append(sample)

    print(
        f"Running load: vus={args.vus} duration={args.duration_sec}s "
        f"budget_p99_ms={args.p99_budget_ms} base={args.base_url}",
        flush=True,
    )
    started = time.perf_counter()
    with concurrent.futures.ThreadPoolExecutor(max_workers=args.vus) as pool:
        futures = [pool.submit(worker) for _ in range(args.vus)]
        concurrent.futures.wait(futures)
    wall_s = time.perf_counter() - started

    latencies = sorted(s.latency_ms for s in samples)
    errors = sum(1 for s in samples if not s.ok)
    total = len(samples)
    error_rate = (errors / total) if total else 1.0
    p50 = percentile(latencies, 50)
    p95 = percentile(latencies, 95)
    p99 = percentile(latencies, 99)
    mean = statistics.fmean(latencies) if latencies else float("nan")

    summary = {
        "total_requests": total,
        "errors": errors,
        "error_rate": round(error_rate, 4),
        "duration_sec": round(wall_s, 2),
        "vus": args.vus,
        "latency_ms": {
            "mean": round(mean, 2),
            "p50": round(p50, 2),
            "p95": round(p95, 2),
            "p99": round(p99, 2),
        },
        "budgets": {
            "p99_ms": args.p99_budget_ms,
            "error_rate": args.error_budget,
        },
        "pass": bool(total > 0 and p99 <= args.p99_budget_ms and error_rate <= args.error_budget),
    }

    print(json.dumps(summary, indent=2))
    with open(args.out, "w", encoding="utf-8") as fh:
        json.dump(summary, fh, indent=2)
        fh.write("\n")
    print(f"Wrote {args.out}", flush=True)

    if not summary["pass"]:
        print(
            f"FAIL: p99={p99:.1f}ms (budget {args.p99_budget_ms}ms), "
            f"error_rate={error_rate:.2%} (budget {args.error_budget:.2%})",
            file=sys.stderr,
        )
        return 1

    print("PASS: within p99 and error budgets")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
