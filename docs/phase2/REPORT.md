# Kronyka Phase 2 Results

> Status: evidence pending. This template is not a claim that the benchmark or availability targets have passed. Fill each table from the raw result artifacts produced by the C1-C10 runbook.

## Run identity

| Field | Baseline | Phase 2 |
|---|---|---|
| Git commit | Pending | Pending |
| Run timestamp (UTC) | Pending | Pending |
| Host / CPU / RAM | Pending | Pending |
| JDK / PostgreSQL / Redis / k6 | Pending | Pending |
| Seed count and distribution | Pending | Pending |
| Feature toggles | All disabled | Pending |
| Raw artifacts | Pending | Pending |

## Performance comparison

| Scenario | Target rate | Baseline req/s | Phase 2 req/s | Baseline p95/p99 | Phase 2 p95/p99 | Failures | Dropped iterations |
|---|---:|---:|---:|---|---|---:|---:|
| Read 200 | 200 req/s | Pending | Pending | Pending | Pending | Pending | Pending |
| Read 400 | 400 req/s | Pending | Pending | Pending | Pending | Pending | Pending |
| Read 600 | 600 req/s | Pending | Pending | Pending | Pending | Pending | Pending |
| Read 1000 | 1000 req/s | Pending | Pending | Pending | Pending | Pending | Pending |
| Login 20 | 20 req/s | Pending | Pending | Pending | Pending | Pending | Pending |
| Login 40 | 40 req/s | Pending | Pending | Pending | Pending | Pending | Pending |
| Read + login | 300 + 40 req/s | Pending | Pending | Pending | Pending | Pending | Pending |
| Dutch flash | 500 buyers + 300 reads/s | Pending | Pending | Pending | Pending | Pending | Pending |
| Vickrey commit | 300 req/s | Pending | Pending | Pending | Pending | Pending | Pending |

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

- Kaggle baseline and Phase 2 benchmark: pending execution.
- Full functional suite with commit/configuration provenance: pending execution.
- Compose and Prometheus runtime checks: pending execution.
- Fault-injection and replica checks: pending execution.
