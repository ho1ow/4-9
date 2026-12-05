# Phase 2 runbook

## Run

```bash
export JWT_SECRET=$(openssl rand -base64 48)          # required (>= 32 bytes), no default
# Baseline behaviour (all Phase 2 toggles off, single instance):
SERVER_PORT=8888 docker compose -p kronyka up -d --build --wait
# Phase 2 stack (gateway, app x2, redis, read replica, monitoring; all toggles on):
SERVER_PORT=8888 docker compose -p kronyka-p2 -f compose.yaml -f compose.phase2.yaml up -d --build --wait
```

| Entry point | URL | Notes |
|---|---|---|
| Gateway (use this) | http://localhost:8000/api | rate limits, body limits, load balancing |
| App 1 direct | http://localhost:8888/api | tests/fixtures only; do not expose in production |
| Grafana | http://localhost:3000 | dashboard "Kronyka Phase 2" |

Turn one improvement off to measure it in isolation, e.g. `KRONYKA_FEATURE_CACHE=false`.

## What changed (by task)

| Task | Change | Toggle |
|---|---|---|
| A1 | `FOR UPDATE` (cancel) / `FOR SHARE` (commit) on the auction row: cancel and commit are serialized | always |
| A2 | usernames case-insensitive; concurrent duplicate register -> 409 | always |
| A3 | commit returns the persisted bid; re-commit refreshes the tie-break time (V15) | always |
| A4 | indexes on `created_at`, `(type, created_at)`, `(type, status, reveal_end_time)`; OFFSET capped at 10 000; keyset cursor | `keyset` (cursor) |
| A5 | use-case layer owns transactions; `show-sql` off; Hikari timeouts | always |
| A6 | Caffeine cache (detail 5 s, list pages 1 s) + Redis pub/sub eviction | `cache` |
| A7 | transactional outbox + relay (SKIP LOCKED) | `outbox` |
| A8 | conditional settle (always) + claim with SKIP LOCKED; scheduler initial delay (V30) | `settle-skip-locked` |
| A9 | buy-now as one `UPDATE ... RETURNING`; optional `max_price` | always |
| A10 | read-only transactions (list, detail) -> replica; falls back to primary when the replica is down | `read-replica` |
| B1 | HMAC checked before Base64 decoding, token <= 2048 chars; Temurin pinned by digest (25.0.5.1) | always |
| B2 | `JWT_SECRET` mandatory, >= 32 bytes, published default rejected | always |
| B3 | seller cannot bid on own auction; floor price >= 1; money upper bounds | always |
| B4 | strict JSON; 404/405/415/413 instead of 500; generic 500 with traceId; no input echo | always |
| B5 | invalid token on public endpoints = anonymous | always |
| B6 | BCrypt bulkhead (CPU - 1 permits, 1 s wait, then 503 + Retry-After); dummy hash for unknown users | `bulkhead` |
| B7 | nginx: auth 10 r/s/IP, buy 2 r/s/token, 16 KB body, header/timeouts, LB + retry, JSON errors | gateway |
| B8 | no `version`/`second_bidder_id` in responses; health without details; no OpenAPI/Scalar in `prod` | always / `prod` |
| C5 | Dutch buy-now supports direct, Redis `SET NX` gate, and Redis Streams queue paths. Compose defaults to the queue; compare all paths before selecting the accepted default. | `dutch-gate`, `dutch-queue` |
| C6 | Resilience4j circuit breaker around Redis; slow-call threshold is 200 ms. | `circuit-breaker` |
| C7 | Prometheus + Grafana, postgres/redis exporters, `pg_stat_statements` | overlay |
| C10 | streaming read replica (hot standby) | overlay |

## Verify

```bash
cd bench
python3 -I functional/suite.py http://localhost:8888                           # expect 90/90
SETUP_URL=http://localhost:8888 python3 -I functional/suite.py http://localhost:8000
REPEAT=3 TAG=phase2 BASE_URL=http://localhost:8000/api K6_RUNTIME=docker scripts/run_baseline.sh
scripts/availability.sh                                                         # writes k6 summaries, probe CSVs and availability_phase2.md
```

### Dutch flash-sale comparison (C5)

Run each mode against the same seeded database, gateway, and CPU limits. The comparison script
checks both app containers' actual toggle values before it starts k6.

```bash
# From the repository root, recreate both apps for each mode:
KRONYKA_FEATURE_DUTCH_GATE=false KRONYKA_FEATURE_DUTCH_QUEUE=false \
  docker compose -p kronyka-p2 -f compose.yaml -f compose.phase2.yaml up -d --no-deps --force-recreate app app2

cd bench
MODE=direct TAG=c5_direct REPEAT=3 BASE_URL=http://localhost:8000/api \
  SETUP_BASE_URL=http://localhost:8888/api bash scripts/run_dutch_comparison.sh

# Repeat after applying gate=true, queue=false to the two app containers.
MODE=gate TAG=c5_gate REPEAT=3 BASE_URL=http://localhost:8000/api \
  SETUP_BASE_URL=http://localhost:8888/api bash scripts/run_dutch_comparison.sh

# Repeat after applying gate=false, queue=true to the two app containers.
MODE=queue TAG=c5_queue REPEAT=3 BASE_URL=http://localhost:8000/api \
  SETUP_BASE_URL=http://localhost:8888/api bash scripts/run_dutch_comparison.sh
```

The first mode's Compose command is shown as an example; set the two feature variables for each
mode before recreating `app` and `app2`. Preserve the same data volume and seed count between modes.
Each run writes raw k6 JSON, summary markdown, and a metadata JSON under `bench/results/`. Compare
successful buys, conflicts, other responses, read p95/p99, buy p95/p99, and dropped iterations.
The script does not decide whether a target passed; review its recorded values against C5.

## Operations

| Task | Command |
|---|---|
| Deploy a new app build without downtime | `ops/rolling-restart.sh --build` (app, then app2; measured 0/1036 failed probes). Add `--config` only after editing gateway/WAF files (edge restart: ~1% errors for 1-2 s) |
| Primary database lost | `ops/failover-to-replica.sh` (measured: writes back after ~31 s; API answers 503 meanwhile) |
| Restore a backup into a scratch DB | `ops/restore-backup.sh [file]` |

Config files are single-file bind mounts: after editing `gateway/*.conf`, `gateway/waf/*` or
`monitoring/*`, **recreate** the container (`--force-recreate`); `nginx -s reload` keeps reading the old file.

## Dutch price delivery (A8)

| Channel | Behaviour | Measured |
|---|---|---|
| `GET /api/auctions/{id}/price` | Browsers: `Cache-Control: no-cache` + `ETag` (revalidate, `304` while unchanged). Gateway: `X-Accel-Expires=<seconds to next price step, <= 10>` (hidden from clients), `proxy_cache` + `proxy_cache_lock` | 30 000 client requests -> 3 reached the app; p95 0 ms; revalidation -> 304 with an empty body |
| Invalidation after sale/cancel | outbox relay sends `X-Cache-Refresh: 1` (honoured only from inside the compose network); nginx bypasses and re-stores the entry | SOLD visible to pollers after median 0.07 s (max 0.12 s) instead of ~11 s; spoofed header from host/WAF ignored |
| `GET /api/auctions/{id}/price/stream` (SSE) | events `price` (on change) and `closed` (sold/cancelled/expired); heartbeat 15 s; 20 streams per IP at the gateway | 200 clients: 200/200 saw the price step and the `closed` event |
