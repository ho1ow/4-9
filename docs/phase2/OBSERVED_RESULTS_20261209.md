# Observed Phase 2 Results — 2026-12-09

> Partial results transcribed from local WSL artifacts under `bench/results/` and Kaggle C1-C3 outputs supplied from `D:\OTHERS\Downloads`. This is not the final Phase 2 report. Values below are observed in the artifacts; missing evidence is marked pending. The C5 summaries are medians across three runs unless a per-run row is shown.

## Run provenance

| Field | Observed value | Evidence / limitation |
|---|---|---|
| Commit recorded by the runs | `80664a6a659309c8b49b4de4f452f274622bb641` | `bench/results/c4_c7_20261209T092336Z/git-commit.txt` and C5 metadata |
| Platform | WSL2, Linux kernel `6.6.87.2-microsoft-standard-WSL2`, x86_64 | C5 metadata |
| CPU | AMD Ryzen 7 6800HS Creator Edition; 4 logical CPUs exposed | C5 metadata; container CPU limits were not recorded here |
| Memory visible to WSL | 8,329,089,024 bytes (about 7.76 GiB) | C5 metadata |
| Host Java | OpenJDK 25.0.1, Homebrew build | Below the Kaggle requirement of Temurin 25.0.5.1; this is a local WSL run, not the official Kaggle run |
| PostgreSQL client | `psql` 16.15 | Compose service image is PostgreSQL 18 Alpine; retain client/server distinction |
| k6 | Docker runtime, image `grafana/k6:latest` | Metadata did not capture the k6 version; r1 log records image digest `sha256:3d8e5c7f1d53ec59408c2ffbd9943602a0985ffcbd4a2430ec00f3ffca89796e` |
| Seed count | Not recorded | C5 metadata has `seed_count: null`; do not claim a fixed 50,000-auction dataset for these C5 comparisons |
| C5 setup and measured URLs | Setup `http://localhost:8888/api`; measured `http://localhost:8000/api` | All three C5 metadata files |
| C5 repeat count | 3 | Raw JSON sets and metadata |
| C5 Dutch mode toggles | Direct: gate=false, queue=false; Gate: true/false; Queue: false/true | C5 metadata generated after the mode runner checked both app containers |
| Other feature toggle values | Not captured in C5 metadata | Values are null; the C5 file does not prove other features were disabled/enabled |

## Kaggle C1-C3 results supplied on 2026-12-09

Both Kaggle ZIPs are unpacked under [`bench/results/kaggle_c1_c3_20261207/`](../../bench/results/kaggle_c1_c3_20261207/). The benchmark bundle contains metadata, summaries, k6 logs, and 30 raw JSON files per phase (10 scenarios × 3 runs). The notebook output contains full app logs and four `pg_stat_statements` snapshots. This is the **second C1-C3 run**; values below are from its summaries packaged with the raw JSON.

The standalone summaries supplied earlier are **run 1**; the ZIP is **rerun 2**. Their differences represent separate benchmark runs and should not be combined. For example, Read 1,000 is 675→951 req/s in run 1 versus 553→947 in run 2, and Phase 2 Login 40 failed is 20.96% versus 27.23%. Run 2 is the primary C1-C3 result because it includes matching raw JSON and metadata for commit, seed, and toggles.

| Field | Phase 1 / Phase 2 |
|---|---|
| Commit | `80664a6a659309c8b49b4de4f452f274622bb641` for both |
| Environment | Linux `6.18.55+`, x86_64; Intel Xeon 2.20 GHz, 4 logical CPUs; 33,658,159,104 bytes RAM visible (~31.35 GiB); process/container limits not recorded |
| Runtime | Temurin Java 25.0.5.1; native k6 2.4.0; PostgreSQL client/server 18.7; Redis 7.0.15 |
| Seed / URL / repeats | 50,000; setup and load both `http://127.0.0.1:8080/api`; three repeats, raw JSON saved |
| Phase 1 toggles | All nine `KRONYKA_FEATURE_*` toggles false |
| Phase 2 toggles | KEYSET, CACHE, OUTBOX, SETTLE_SKIP_LOCKED, BULKHEAD, CIRCUIT_BREAKER, DUTCH_QUEUE=true; DUTCH_GATE and READ_REPLICA=false |
| Matrix time UTC | Phase 1 15:35:50–15:56:13; Phase 2 16:08:57–16:29:31 on 2026-12-09 |

Metadata does not explicitly record a separate warm-up step or its exclusion, and the read replica was disabled. `bench/results/` is ignored by git, so the unpacked evidence is local to this workspace unless archived separately.

| Scenario | Actual req/s, Phase 1 → 2 | Failed %, Phase 1 → 2 | Dropped, Phase 1 → 2 | Key p95/p99 (ms), Phase 1 → 2 |
|---|---:|---:|---:|---|
| Read 200 | 193 → 190 | 0 → 0 | n/a → n/a | 13/21 → 9/12 |
| Read 400 | 356 → 379 | 0.61 → 0 | 668 → n/a | 1,918/2,762 → 4/12 |
| Read 600 | 434 → 568 | 23.65 → 0 | 3,176 → n/a | 3,059/3,097 → 5/16 |
| Read 1,000 | 553 → 947 | 45.48 → 0 | 10,969 → n/a | 3,107/3,181 → 9/33 |
| Read 300 alone | 288 → 285 | 0 → 0 | n/a → n/a | 22/47 → 4/12 |
| Login 20 | 21 → 21 | 0 → 0 | n/a → n/a | 112/126 → 119/128 |
| Login 40 | 34 → 36 | 6.56 → 27.23 | n/a → n/a | 4,874/6,122 → 1,122/1,137 |
| Read 300 + login 40 | 236 → 263 | 47.48 → 4.48 | 938 → n/a | Read 3,258/3,367 → 38/101; login 3,333/3,401 → 1,180/1,236 |
| Dutch flash | 180 → 165 | 3.71 → 3.70 | 69 → 13 | Read 71/490 → 10/544; buy 848/933 → 717/777 |
| Vickrey commit 300 | 249 → 239 | 0 → 0 | n/a → n/a | 17/26 → 16/22 |

Phase 2 substantially improves high-volume reads and mixed read/login throughput and latency. The serious exception is Login 40: latency improves, while failed rises from 6.56% to 27.23%. Raw JSON has per-run `http_req_failed` but no HTTP status breakdown, so it does not establish that the failures are intentional bulkhead rejections. Dutch throughput also declines and buy latency remains high; `dropped` is lower in the summary (69 → 13).

The full Phase 1 app log has 29 `ERROR`, 100,726 `WARN`, and 52 Hikari timeout entries. One timeout records 10 active connections, 0 idle, 1,044 waiting and a 3,017 ms acquisition timeout. Phase 2 has 0 `ERROR` and 4 `WARN` (three occur while Redis closes on shutdown). This supports pool exhaustion as an observed baseline bottleneck.

Within each phase, the two `pg_stat_statements` files are byte-identical. They are not independent pre/post snapshots; the query stats cannot support phase comparisons. The files also lack database/user identifiers, and duplicate query IDs occur.


## C4/C7 and functional suite

Evidence directory: [`bench/results/c4_c7_20261209T092336Z/`](../../bench/results/c4_c7_20261209T092336Z/).

| Check | Observed result | Interpretation |
|---|---|---|
| Compose services | 14 services listed; all shown `Up`; configured healthchecks in the snapshot report healthy | `compose-services.txt`, `compose-ps.txt`; this is a captured snapshot, not the current live state |
| App health | `app` and `app2` healthy; gateway healthy | `compose-ps.txt`, `app-health.txt`, `gateway-health.txt` |
| PostgreSQL host port | `5432/tcp: null` | No host-published primary PostgreSQL port in the captured Compose config |
| PostgreSQL extension | `pg_stat_statements` present | `pg-stat-statements.txt`; no useful top-query rows were captured in this artifact |
| Prometheus targets | 4/4 up: app, app2, PostgreSQL exporter, Redis exporter | `prometheus-targets.json` |
| Prometheus rules | `promtool` success; 16 rules; every listed rule has `health=ok` | `promtool-rules.txt`, `prometheus-rules-summary.txt` |
| Metrics endpoint from internal Prometheus path | Successful scrape evidence in target list; both app targets up | `prometheus-targets.json` |
| Public metrics path | Gateway returned HTTP 404 | `gateway-prometheus-status.txt`, `gateway-prometheus-body.txt` |
| Outbox gauge | `kronyka_outbox_pending 0.0` | Metric is present, but only one zero sample was captured; value-change behavior remains unverified |
| Functional suite direct | **90/90 pass** | `suite_direct.json`, `suite-direct.log` |
| Functional suite via gateway | **89/90 pass** | One failure: “buy-dutch on Vickrey expected 400” received `429 Too many requests`; likely gateway rate-limit interaction. Retest the case in isolation before treating it as an application regression or accepting the gateway suite |

## C5 Dutch flash comparison

The table is the median of the three runs from the checked-in summaries. Latency is milliseconds. `http_req_failed` counts expected 409 loser responses as failed HTTP requests, so it is not the unexpected-error rate by itself. The raw JSON status counters are the more useful correctness evidence.

| Mode | Actual req/s median | k6 HTTP failed % median | Read p95 / p99 (ms) | Buy p95 / p99 (ms) | Buy status counts | Dropped iterations in summary | C5 assessment |
|---|---:|---:|---:|---:|---|---:|---|
| Direct | 153 | 3.70% | 58 / 588 | 928 / 1,105 | r1: 1 / 473 / 26; r2: 1 / 499 / no `buy_other` metric; r3: 1 / 499 / no `buy_other` metric | 724 in r1; metric omitted in r2/r3 | First run had 26 non-200/409 buy responses and elevated read errors; median read p95 misses the <50 ms target |
| Redis gate | 155 | 3.71% | 18 / 684 | 665 / 876 | All three runs: 1 / 499 / no `buy_other` metric | r1 241; r2 67; metric omitted in r3 | Correct 1/499 counts and read p95 target observed; buy p95 is not <20 ms |
| Redis Streams queue | 155 | 3.71% | 7 / 192 | 432 / 518 | All three runs: 1 / 499 / no `buy_other` metric | r1 76; r2 42; metric omitted in r3 | Best observed read and buy latency among the three modes, but buy p95 is not <20 ms |

Raw run files:

- Direct: `bench/results/c5_direct_r1.json` through `c5_direct_r3.json`; [`summary_c5_direct.md`](../../bench/results/summary_c5_direct.md); [`c5_direct_metadata.json`](../../bench/results/c5_direct_metadata.json).
- Gate: `bench/results/c5_gate_r1.json` through `c5_gate_r3.json`; [`summary_c5_gate.md`](../../bench/results/summary_c5_gate.md); [`c5_gate_metadata.json`](../../bench/results/c5_gate_metadata.json).
- Queue: `bench/results/c5_queue_r1.json` through `c5_queue_r3.json`; [`summary_c5_queue.md`](../../bench/results/summary_c5_queue.md); [`c5_queue_metadata.json`](../../bench/results/c5_queue_metadata.json).

### C5 interpretation and caveats

- Gate and queue returned one 200 and 499 409 responses in all three runs. Direct did so in runs 2 and 3; run 1 recorded 26 `buy_other` responses and only 473 conflicts.
- Read p95 was below 50 ms for gate and queue, but above the target for direct. Queue had the lowest observed p95/p99 for both read and buy among these three local runs.
- The plan's queue loser-latency target (<20 ms p95) was not met: queue `buy_rt` p95 was 432 ms. C5 therefore does not pass all stated latency targets.
- `buy_other` is omitted from k6 JSON in runs where its counter was not emitted. The existing `summary_c5_direct.md` reports `1 / 499 / 26` because its median helper ignores missing samples; do not read that as the median across all runs. Interpret the per-run raw JSON instead.
- `dropped_iterations` is likewise omitted from some JSON runs. The summary median is computed only from emitted samples. Preserve per-run values; do not interpret an omitted metric as a confirmed zero without checking the k6 run output.
- The dashboard/Prometheus capture does not include the gate-rejected counter during the C5 runs or database update volume. Those C5 measurements remain pending.

## C8 availability runs

Evidence: `bench/results/phase2_avail_*.{json,log}`, matching `*_events.csv` and `*_probe.csv`, and [`availability_phase2.md`](../../bench/results/availability_phase2.md). k6 was configured for 200 req/s; observed HTTP request throughput was about 191–192 req/s. k6 reported 0% failed requests in each run. The dropped-iteration metric is omitted from the raw exports and is therefore recorded as unavailable here.

| Fault | Fault window from events (UTC) | Window length | Observed req/s | Failed % | Read p95 / p99 (ms) | Probe failures in fault window | First successful probe after restore |
|---|---|---:|---:|---:|---|---:|---:|
| Stop app2 | 13:18:15.812–13:18:31.791 | 15.979 s | 191.48 | 0.00% | 10 / 33 | 0/57 | 0.10 s |
| Stop Redis | 13:19:04.023–13:19:20.213 | 16.190 s | 192.05 | 0.00% | 10 / 30 | 0/55 | 0.01 s |
| Stop replica | 13:19:52.070–13:20:08.051 | 15.981 s | 192.38 | 0.00% | 7 / 26 | 0/56 | 0.26 s |
| Restart primary | 13:20:40.036–13:20:41.110 | 1.074 s | 191.56 | 0.00% | 5 / 11 | 0/3 | 0.13 s |

These runs support that the sampled read workload had no failed requests during these fault windows. The primary restart window was short and only three probes fell inside it. This evidence does not establish write availability or prove a specific circuit state transition.

## Still missing for the final Task C report

- Kaggle C1-C3 now have metadata, 30 raw JSON per phase, exact commit/toggles, 50,000 seed, environment versions, and three runs per scenario. Still missing: explicit warm-up exclusion evidence, process/container CPU/RAM limits, and HTTP status breakdown for Login 40.
- C5 fixed-dataset provenance, non-Dutch toggle values, gate-rejected counter, database update volume, and a decision on the <20 ms queue buy-latency miss.
- A corrected summary or clear per-run handling for k6 metrics omitted when no sample is emitted.
- Circuit breaker state/fallback-counter time series across Redis down/up; the read availability run alone is not proof of C6.
- Outbox metric changing from a non-zero pending value through relay; the captured sample is only `0.0`.
- CPU and memory at saturation; top-query before/after evidence with meaningful query statistics.
- Replica SQL showing `pg_stat_replication` state `streaming`, measured lag, marker propagation, and routing verification. The replica-stop read run is useful fallback evidence but does not replace these checks.
- A gateway Functional Suite rerun that avoids or isolates the rate-limited test and explains the 429.

## Artifact index

- C4/C7 bundle directory: [`bench/results/c4_c7_20261209T092336Z/`](../../bench/results/c4_c7_20261209T092336Z/).
- C5 summaries: [`summary_c5_direct.md`](../../bench/results/summary_c5_direct.md), [`summary_c5_gate.md`](../../bench/results/summary_c5_gate.md), [`summary_c5_queue.md`](../../bench/results/summary_c5_queue.md).
- C8 summary: [`availability_phase2.md`](../../bench/results/availability_phase2.md).
