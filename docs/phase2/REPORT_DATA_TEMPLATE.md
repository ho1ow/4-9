# Phase 2 Report Data Collection Template

> Fill this worksheet from actual command output, raw benchmark files, Prometheus, Grafana, and SQL results. Do not enter estimates as measurements. Use `N/A` only when a metric does not apply, and explain why.

## 1. Run identity and comparability

Complete one row per run. Baseline and Phase 2 must use the same host, resource limits, seed size, scenario settings, and repeat count unless the difference is explicitly documented.

| Field | Baseline | Phase 2 | Source / notes |
|---|---|---|---|
| Run tag | `[fill]` | `[fill]` | |
| Git commit SHA | `[fill]` | `[fill]` | `git rev-parse HEAD` |
| Run start UTC | `[fill]` | `[fill]` | Metadata JSON |
| Run end UTC | `[fill]` | `[fill]` | Metadata JSON |
| Host / environment | `[fill]` | `[fill]` | Kaggle or local host name |
| OS / kernel | `[fill]` | `[fill]` | Environment fingerprint |
| CPU model | `[fill]` | `[fill]` | `lscpu` / metadata |
| Available logical CPUs | `[fill]` | `[fill]` | `lscpu` / metadata |
| CPU limit used by app | `[fill]` | `[fill]` | Container limits or notebook process |
| CPU limit used by PostgreSQL | `[fill]` | `[fill]` | Container limits or notebook process |
| Total RAM / memory limits | `[fill]` | `[fill]` | Fingerprint and Compose limits |
| JDK vendor and full version | `[fill]` | `[fill]` | `java -version` |
| PostgreSQL version | `[fill]` | `[fill]` | `psql --version` or server output |
| Redis version | `[fill]` | `[fill]` | `redis-server --version` |
| k6 version and runtime | `[fill]` | `[fill]` | Native or Docker; metadata |
| Seed count | `[fill]` | `[fill]` | Expected: 50,000 for official Kaggle run |
| Seed distribution | `[fill]` | `[fill]` | Vickrey / Dutch counts |
| Seed random seed | `[fill]` | `[fill]` | `SEED_RANDOM_SEED` |
| Warm-up | `[fill]` | `[fill]` | Expected: one 30-second read run, excluded |
| Measured repeats | `[fill]` | `[fill]` | Expected: 3 |
| Measured URL | `[fill]` | `[fill]` | Direct app or gateway; keep consistent |
| Setup URL | `[fill]` | `[fill]` | Direct app URL |
| Feature toggles | `[fill]` | `[fill]` | Record each `KRONYKA_FEATURE_*` value |
| Raw artifact directory | `[fill]` | `[fill]` | Include a stable path or link |

### Feature toggle record

| Toggle | Baseline | Phase 2 | Notes |
|---|---|---|---|
| `KEYSET` | `[fill]` | `[fill]` | |
| `CACHE` | `[fill]` | `[fill]` | |
| `OUTBOX` | `[fill]` | `[fill]` | |
| `SETTLE_SKIP_LOCKED` | `[fill]` | `[fill]` | |
| `BULKHEAD` | `[fill]` | `[fill]` | |
| `DUTCH_GATE` | `[fill]` | `[fill]` | |
| `DUTCH_QUEUE` | `[fill]` | `[fill]` | |
| `CIRCUIT_BREAKER` | `[fill]` | `[fill]` | |
| `READ_REPLICA` | `[fill]` | `[fill]` | Not enabled in the Kaggle single-app run |

## 2. Functional regression results (C1/C9)

| Target | Baseline | Phase 2 | Evidence / explanation |
|---|---:|---:|---|
| Total cases | `[fill]` | `[fill]` | |
| Passed | `[fill]` | `[fill]` | |
| Failed | `[fill]` | `[fill]` | |
| Skipped / not run | `[fill]` | `[fill]` | Explain each omission |
| Failure names and cause | `[fill]` | `[fill]` | Link to suite JSON and logs |
| JSON result path | `[fill]` | `[fill]` | |

## 3. Load test results (C1/C3/C9)

Copy the median values from the generated summary. Use the same units throughout: request rate in req/s, latency in milliseconds, error rate in percent, and dropped iterations as a count.

| Scenario | Target rate / shape | Baseline actual req/s | Phase 2 actual req/s | Baseline failed % | Phase 2 failed % | Baseline dropped | Phase 2 dropped | Baseline p95 / p99 (ms) | Phase 2 p95 / p99 (ms) | Baseline raw JSON | Phase 2 raw JSON |
|---|---|---:|---:|---:|---:|---:|---:|---|---|---|---|
| Read 200 | 200 req/s | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[path]` | `[path]` |
| Read 400 | 400 req/s | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[path]` | `[path]` |
| Read 600 | 600 req/s | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[path]` | `[path]` |
| Read 1,000 | 1,000 req/s | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[path]` | `[path]` |
| Login 20 | 20 req/s | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[path]` | `[path]` |
| Login 40 | 40 req/s | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[path]` | `[path]` |
| Read alone | 300 req/s | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[path]` | `[path]` |
| Read + login | 300 + 40 req/s | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[path]` | `[path]` |
| Dutch flash | 500 buyers + 300 reads/s | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[path]` | `[path]` |
| Vickrey commit | 300 req/s | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[path]` | `[path]` |

### Endpoint latency detail

Record p95 and p99 separately for endpoints present in each scenario. Leave a cell `N/A` if the endpoint trend is not emitted by that scenario.

| Scenario / endpoint trend | Baseline p95 (ms) | Baseline p99 (ms) | Phase 2 p95 (ms) | Phase 2 p99 (ms) | Notes |
|---|---:|---:|---:|---:|---|
| Read aggregate (`read_rt`) | `[fill]` | `[fill]` | `[fill]` | `[fill]` | |
| Auction list (`list_rt`) | `[fill]` | `[fill]` | `[fill]` | `[fill]` | |
| Auction detail (`detail_rt`) | `[fill]` | `[fill]` | `[fill]` | `[fill]` | |
| Dutch price (`price_rt` / `price_poll_rt`) | `[fill]` | `[fill]` | `[fill]` | `[fill]` | |
| Login (`login_rt`) | `[fill]` | `[fill]` | `[fill]` | `[fill]` | |
| Dutch buy (`buy_rt`) | `[fill]` | `[fill]` | `[fill]` | `[fill]` | |
| Vickrey commit (`commit_rt`) | `[fill]` | `[fill]` | `[fill]` | `[fill]` | |
| Reveal (`reveal_rt`) | `[fill]` | `[fill]` | `[fill]` | `[fill]` | |

## 4. Dutch flash comparison (C5)

Fill one row per mode from the three repeated runs. Record toggle values as read from both running app containers, not just the shell command used to start them.

| Mode | App/app2 toggle values verified | Buy 200 count | Buy 409 count | Other status / timeout count | Buy p95 / p99 (ms) | Read p95 / p99 during flash (ms) | Dropped iterations | DB update count / evidence | Gate rejected counter | Meets target? |
|---|---|---:|---:|---:|---|---|---:|---|---:|---|
| Direct | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | N/A | `[yes/no + why]` |
| Redis gate | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[yes/no + why]` |
| Redis Streams queue | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | N/A | `[yes/no + why]` |

**Selected default and reason:** `[fill from measured evidence]`

**Redis outage / timeout behavior observed:** `[fill]`

**C5 artifact paths:** `[raw JSON, summary, metadata, Prometheus/Grafana evidence]`

## 5. CPU, memory, and database query evidence (C3/C9)

Use measurements captured while the workload is at saturation. State whether CPU is a percentage of one core, total host CPU, or a container limit.

| Resource measurement | Baseline | Phase 2 | Unit / method / artifact |
|---|---:|---:|---|
| App CPU at saturation | `[fill]` | `[fill]` | `[% of limit or cores]` |
| PostgreSQL CPU at saturation | `[fill]` | `[fill]` | `[% of limit or cores]` |
| App memory at saturation | `[fill]` | `[fill]` | `[MiB]` |
| PostgreSQL memory at saturation | `[fill]` | `[fill]` | `[MiB]` |
| Host memory pressure / swap | `[fill]` | `[fill]` | `[fill]` |

| Query rank | Baseline query ID / normalized query | Calls | Total execution time (ms) | Mean execution time (ms) | Rows | Phase 2 query ID / normalized query | Calls | Total execution time (ms) | Mean execution time (ms) | Rows | Interpretation |
|---:|---|---:|---:|---:|---:|---|---:|---:|---:|---:|---|
| 1 | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` |
| 2 | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` |
| 3 | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` |

**SQL snapshot paths:** Baseline `[path]`; Phase 2 `[path]`.

## 6. Compose, monitoring, and Redis resilience (C4/C6/C7)

| Check | Observed result | Pass / fail / pending | Evidence path or URL |
|---|---|---|---|
| Merged Compose service list | `[fill]` | `[fill]` | |
| Service health/status | `[fill]` | `[fill]` | `docker compose ps` output |
| App and app2 startup errors | `[fill]` | `[fill]` | Log excerpts |
| Primary database host port unpublished | `[fill]` | `[fill]` | Compose config / port inspection |
| `pg_stat_statements` available | `[fill]` | `[fill]` | SQL output |
| Prometheus targets up (expected 4) | `[fill]` | `[fill]` | `/api/v1/targets` JSON or screenshot |
| Prometheus rules healthy | `[fill]` | `[fill]` | `/api/v1/rules` JSON |
| `promtool check rules` | `[fill]` | `[fill]` | Command output |
| Metrics endpoint internal access | `[fill]` | `[fill]` | Command output |
| Metrics endpoint blocked through public gateway | `[fill]` | `[fill]` | HTTP status / response |
| Outbox pending metric present and changes | `[fill]` | `[fill]` | Metric samples / screenshot |
| Dashboard panels load | `[fill]` | `[fill]` | Screenshot |

### Redis outage and circuit breaker

| Measurement | Before outage | During outage | After Redis restore | Evidence |
|---|---|---|---|---|
| Redis health | `[fill]` | `[fill]` | `[fill]` | |
| Circuit state (`0=closed`, `1=half-open`, `2=open`) | `[fill]` | `[fill]` | `[fill]` | Prometheus query / graph |
| Redis fallback counter | `[fill]` | `[fill]` | `[fill]` | Prometheus query / graph |
| Read request failure percentage | `[fill]` | `[fill]` | `[fill]` | k6 JSON |
| Application log / fallback path | `[fill]` | `[fill]` | `[fill]` | Log excerpt |

## 7. Availability and recovery (C8)

Recovery time is the interval from the recorded restore timestamp until the first successful probe. Include the raw event and probe CSV files so the value can be reproduced.

| Fault scenario | Fault start UTC | Restore UTC | k6 failed % | Read p95 / p99 (ms) | Dropped iterations | Probe failures during fault | Observed recovery time (s) | Alert transition | Artifact paths |
|---|---|---|---:|---|---:|---|---:|---|---|
| Stop app2 | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` |
| Stop Redis | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` |
| Stop read replica | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` |
| Restart primary PostgreSQL | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` | `[fill]` |

## 8. Read replica behavior (C10)

| Check | Observed value | Evidence path / SQL output |
|---|---|---|
| `pg_stat_replication.application_name` | `[fill]` | |
| `pg_stat_replication.state` | `[fill; expected streaming]` | |
| Replication lag during idle period | `[fill]` | `[bytes or time; state method]` |
| Replication lag during load | `[fill]` | `[bytes or time; state method]` |
| Known primary marker visible on replica | `[fill]` | |
| List/detail routed to replica | `[fill]` | Explain evidence source |
| Write/purchase/settlement paths remain on primary | `[fill]` | Explain evidence source |
| Read behavior after replica stopped | `[fill]` | |
| Replica-up metric / alert after stop | `[fill]` | |

## 9. Interpretation and completion decision

**Largest measured improvement:** `[metric, before, after, artifact]`

**Targets passed:** `[list target and evidence]`

**Targets missed:** `[list target, measured value, likely cause, next action]`

**Trade-offs observed:** `[cache staleness, replica lag, Dutch gate vs queue, Redis fallback]`

**Unverified or unavailable evidence:** `[list]`

**Overall Task C status:** `[complete / incomplete / blocked by named evidence]`

Do not set `complete` while required C1-C10 acceptance evidence is missing. Link this worksheet and all raw evidence from `docs/phase2/REPORT.md` after the measurements are collected.
