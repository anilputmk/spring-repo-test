// Optional k6 variant of load/orders-lookup.py (install k6 separately if desired).
// Defaults match PLATFORM_RULES: 20 VUs, 45s, p99 <= 500ms.

import http from "k6/http";
import { check, sleep } from "k6";

export const options = {
  vus: 20,
  duration: "45s",
  thresholds: {
    http_req_duration: ["p(99)<500"],
    http_req_failed: ["rate<0.01"],
  },
};

const BASE = __ENV.BASE_URL || "http://127.0.0.1:8080";

export default function () {
  const id = Math.floor(Math.random() * 500) + 1;
  const res = http.get(`${BASE}/orders/${id}`);
  check(res, { "status is 200": (r) => r.status === 200 });
  sleep(0.01);
}
