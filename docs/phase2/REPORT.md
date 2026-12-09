# Kronyka Phase 2 Results

> Status: evidence pending. This template is not a claim that the benchmark or availability targets have passed. Fill each table from the raw result artifacts produced by the C1-C10 runbook.

## Run identity

| Field | Baseline | Phase 2 |
|---|---|---|
| Git commit | `80664a6a659309c8b49b4de4f452f274622bb641` | `80664a6a659309c8b49b4de4f452f274622bb641` |
| Run timestamp (UTC) | 2026-12-09 15:35:50–15:56:13 | 2026-12-09 16:08:57–16:29:31 |
| Host / CPU / RAM | Kaggle Linux x86_64; Intel Xeon 2.20 GHz, 4 logical CPUs; 33,658,159,104 bytes visible RAM | Same reported environment |
| JDK / PostgreSQL / Redis / k6 | Temurin 25.0.5.1 / client and server 18.7 / 7.0.15 / native 2.4.0 | Same reported versions |
| Seed count and distribution | 50,000; distribution details pending | 50,000; distribution details pending |
| Feature toggles | All nine `KRONYKA_FEATURE_*` toggles false | KEYSET, CACHE, OUTBOX, SETTLE_SKIP_LOCKED, BULKHEAD, CIRCUIT_BREAKER, DUTCH_QUEUE true; DUTCH_GATE and READ_REPLICA false |
| Raw artifacts | [`kaggle_c1_c3_20261207`](../../bench/results/kaggle_c1_c3_20261207/bench-results/results/) | Same directory; raw JSON, summary, metadata and k6 logs |

## Performance comparison

| Scenario | Target rate | Baseline req/s | Phase 2 req/s | Baseline p95/p99 | Phase 2 p95/p99 | Failures | Dropped iterations |
|---|---:|---:|---:|---|---|---:|---:|
| Read 200 | 200 req/s | 193 | 190 | 13/21 ms | 9/12 ms | 0% / 0% | n/a / n/a |
| Read 400 | 400 req/s | 356 | 379 | 1,918/2,762 ms | 4/12 ms | 0.61% / 0% | 668 / n/a |
| Read 600 | 600 req/s | 434 | 568 | 3,059/3,097 ms | 5/16 ms | 23.65% / 0% | 3,176 / n/a |
| Read 1000 | 1000 req/s | 553 | 947 | 3,107/3,181 ms | 9/33 ms | 45.48% / 0% | 10,969 / n/a |
| Login 20 | 20 req/s | 21 | 21 | 112/126 ms | 119/128 ms | 0% / 0% | n/a / n/a |
| Login 40 | 40 req/s | 34 | 36 | 4,874/6,122 ms | 1,122/1,137 ms | 6.56% / 27.23% | n/a / n/a |
| Read + login | 300 + 40 req/s | 236 | 263 | Read 3,258/3,367 ms | Read 38/101 ms | 47.48% / 4.48% | 938 / n/a |
| Dutch flash | 500 buyers + 300 reads/s | 180 | 165 | Read 71/490; buy 848/933 ms | Read 10/544; buy 717/777 ms | 3.71% / 3.70% | 69 / 13 |
| Vickrey commit | 300 req/s | 249 | 239 | 17/26 ms | 16/22 ms | 0% / 0% | n/a / n/a |

## Dutch C5 mode comparison

| Mode | Toggle values verified | Buy 200 / 409 / other | Buy p95/p99 | Read p95/p99 during flash | DB update volume | Target result |
|---|---|---|---|---|---|---|
| Direct | Pending | Pending | Pending | Pending | Pending | Pending |
| Redis gate | Pending | Pending | Pending | Pending | Pending | Pending |
| Redis Streams queue | Pending | Pending | Pending | Pending | Pending | Pending |

## Availability, monitoring, and replica evidence

| Check | Result | Evidence link |
|---|---|---|
| Compose service health and app logs | Pending | Pending |
| Prometheus scrape targets and rules | Pending | Pending |
| Outbox pending gauge | Pending | Pending |
| Redis circuit open and recovery | Pending | Pending |
| Stop app2 | Pending | Pending |
| Stop Redis | Pending | Pending |
| Stop read replica | Pending | Pending |
| Restart primary PostgreSQL | Pending | Pending |
| Read-replica streaming state and lag | Pending | Pending |
| Read routing and fallback | Pending | Pending |

## Database and resource evidence

- Baseline app CPU at saturation: pending.
- Phase 2 app CPU at saturation: pending.
- Baseline PostgreSQL CPU at saturation: pending.
- Phase 2 PostgreSQL CPU at saturation: pending.
- Baseline top `pg_stat_statements` queries: pending.
- Phase 2 top `pg_stat_statements` queries: pending.
- Grafana screenshots: pending.

## Interpretation and trade-offs

Fill this section only after comparing the captured results. Explain which bottleneck moved, which target passed or failed, and the measured trade-offs for caching, read-replica lag, Dutch gate versus queue, and Redis fallback.

## Outstanding work

- Kaggle baseline and Phase 2 benchmark: captured with metadata and raw runs; warm-up execution is visible in the notebook log. Resolve the duplicated Phase 1 benchmark output and investigate Login 40 failure codes.
- Full functional suite with commit/configuration provenance: pending execution.
- Compose and Prometheus runtime checks: pending execution.
- Fault-injection and replica checks: pending execution.
