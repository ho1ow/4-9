# Phase 2 Task C Execution Plan

> **For agentic workers:** Use this checklist task by task. Keep each completed task's evidence with the Phase 2 results so another reviewer can reproduce the conclusion.

**Goal:** Complete Task C by producing reproducible before/after measurements and verified operational evidence for the Phase 2 stack, Redis paths, monitoring, availability, and read replica.

**Architecture:** Use one controlled benchmark environment and a fixed dataset. Run the functional suite and load scenarios against the baseline configuration, then against the Phase 2 configuration. Use Compose for the full operational stack, Prometheus/Grafana for evidence, and fault injection to verify fallback and recovery.

**Tech Stack:** Kotlin/Spring Boot application, PostgreSQL 18, Redis, Docker Compose, Nginx, k6, Python benchmark scripts, Prometheus, Grafana, PostgreSQL/Redis exporters, Kaggle notebook, Temurin JDK 25.

**Spec:** `phase2-task-C.md`, `phase2-baseline-and-plan.md`, `docs/phase2/RUNBOOK.md`, and `docs/phase2/STRUCTURE.md`.

## Global Constraints

- Use the same host, CPU/RAM limits, application build, seed data, k6 scenarios, and run count for before/after comparisons.
- Record the Git commit, toggle values, environment details, seed size, and run timestamp with every result set.
- Keep `JWT_SECRET` outside committed files and provide a value of at least 32 bytes when starting the app.
- Keep PostgreSQL as the source of truth; Redis gate/queue failures must use the documented database fallback.
- Keep all monetary values as `Long`/`BIGINT` and persistence on Exposed SQL DSL.
- Write repository documentation and comments in English.
- Do not report a target as achieved based only on code presence; attach command output or a result artifact.

## Review Focus

- **Benchmark comparability:** baseline and after runs use identical hardware limits, dataset, scenario rates, and repeat counts.
- **Result provenance:** each JSON/summary can be tied to a commit, configuration, environment, and timestamp.
- **Dutch races:** exactly one buyer succeeds; all losers receive the expected conflict response without hiding timeouts or other errors as conflicts.
- **Redis outage:** optional Redis failure does not fail core auction requests, and circuit state/fallback metrics show the degradation path.
- **Replica staleness and failure:** only approved reads use the replica; purchase/price/write paths remain on primary and replica failure falls back as designed.

---

## Current Starting Point

- Code preparation is present: native/Docker k6 selection, three-repeat baseline runner, median summary, per-run metadata, seed checks, C5 mode comparison, availability probes/reporting, and a Kaggle notebook.
- Kaggle notebook execution evidence is available in the supplied log and result bundle. The notebook now has code to preserve a warm-up manifest, prevent duplicate phase execution in one kernel, bind both phases to a unique run ID, record Login 40 HTTP status counts, sample CPU/RAM with scenario timing events, and reset `pg_stat_statements` after seeding. These additions still require one clean Kaggle rerun and review of the produced artifacts. Compose/Prometheus, fault-injection, and replica acceptance are tracked separately below.
- Treat any earlier functional result such as 73/90 as an unverified snapshot unless tied to a commit, configuration, and environment. Rerun it and retain provenance.
- Compose currently defaults to Redis Streams queue enabled and Dutch gate disabled. The C5 runner supports direct, gate, and queue modes; select the accepted mode from measured evidence.
- `ResilientCall.kt` now uses the specified 200 ms slow-call threshold. Verify circuit transitions and fallback behavior at runtime before accepting C6.
- `OutboxRelay` registers `kronyka_outbox_pending` when enabled. Verify its presence and behavior at runtime before accepting C7.

### Coding completion versus execution acceptance

Repository-side preparation is complete for this pass. Keep all C1-C10 acceptance boxes below unchecked until each runtime command has run and its evidence is saved. The Kaggle notebook, Compose services, Prometheus/Grafana, Dutch mode comparison, fault scenarios, and streaming replication require execution in their target environment.

## Files and Evidence Layout

Use these existing paths unless the benchmark environment requires a notebook-specific output directory:

- Modify as needed: `bench/kaggle/README.md`, `bench/scripts/run_baseline.sh`, `bench/scripts/summarize.py`, `bench/scripts/availability.sh`, `compose.phase2.yaml`, `src/main/kotlin/example/kronyka/infrastructure/resilience/ResilientCall.kt`, `monitoring/prometheus/rules/kronyka.rules.yml`.
- Create: `bench/kaggle/phase2_benchmark.ipynb` to run the official sequence end to end.
- Create by running the notebook: `bench/results/summary_phase1.md`, `bench/results/summary_phase2.md`, and raw `bench/results/*.json` outputs.
- Create by running the availability script: `bench/results/availability_phase2.md` with fault windows and recovery measurements.
- Create: `docs/phase2/REPORT.md` with the final comparison, plots/screenshots, evidence, and trade-offs.
- Create: `bench/results/run-metadata.json` (or an equivalent metadata file per run) recording commit, UTC timestamp, CPU/RAM, JDK, PostgreSQL/Redis versions, seed count, toggle values, and scenario parameters.

## Execution Order

### Task C1: Make the benchmark kit reproducible

**Files:** `bench/k6/baseline.js`, `bench/seed/seed.py`, `bench/scripts/run_k6.sh`, `bench/scripts/run_baseline.sh`, `bench/scripts/summarize.py`, `bench/functional/suite.py`.

- [ ] Confirm the documented scenarios exist: `read`, `login`, `mixed_auth`, `dutch_flash`, and `commit`.
- [ ] Confirm setup traffic uses the direct app URL (`SETUP_BASE_URL`/`SETUP_URL`) while measured traffic uses the intended public/gateway URL.
- [ ] Run the functional suite and save its JSON output under `bench/results/`, not only as an unlabelled root-level snapshot.
- [ ] Run the load suite with `REPEAT=3`; verify one warm-up is excluded and three measured repetitions exist for every scenario.
- [ ] Inspect the generated summary for req/s, failure percentage, dropped iterations, endpoint p95/p99, and Dutch 200/409 counts. Fix the summarizer if a required metric is absent or parsed as zero because the k6 metric is missing.
- [ ] Save a metadata file next to the results with commit, configuration, environment, seed count, and run date.

**Acceptance:** one documented command produces raw JSON and a summary with all required fields; the summary can be reproduced from the raw files.

### Task C2: Build and run the official Kaggle notebook

**Files:** create `bench/kaggle/phase2_benchmark.ipynb`; maintain `bench/kaggle/setup_kaggle.sh` and `bench/kaggle/README.md`.

- [ ] Create notebook cells for environment setup, environment fingerprint, app/database start, build, seed, baseline, Phase 2 run, and artifact collection.
- [ ] Execute the notebook from a clean Kaggle session with internet enabled; confirm PostgreSQL 18, Redis, Nginx, k6, and Temurin are installed.
- [ ] Save `lscpu`, AVX-512 flags, and `java -version`; require Java 25.0.5.1 or newer.
- [ ] Fix any package, service, permission, or startup issues revealed by the real Kaggle image; do not mark the setup complete from static inspection alone.
- [ ] Ensure notebook output retains raw k6 JSON, summaries, and metadata after the session finishes.

**Acceptance:** a clean notebook run reaches the benchmark cells without manual fixes and preserves all environment and result artifacts.

### Task C3: Produce the official baseline

**Inputs:** completed C1/C2; use the same Kaggle machine and data shape as the Phase 2 run.

- [ ] Start the baseline behavior. Prefer the same Phase 2 build with every Phase 2 feature toggle disabled for a direct toggle comparison; if also running commit `12b4314`, label it as a separate historical baseline.
- [ ] Seed 50,000 auctions using `bench/seed/seed.py`; record the seed count and distribution.
- [ ] Run `REPEAT=3 TAG=phase1 BASE_URL=... bench/scripts/run_baseline.sh`.
- [ ] Verify `bench/results/summary_phase1.md` exists and includes all required endpoint and workload metrics.
- [ ] Record CPU usage for app and database at saturation and capture PostgreSQL query statistics (`pg_stat_statements`) for the dominant baseline queries.

**Acceptance:** baseline JSON, metadata, summary, CPU evidence, and query evidence are retained. This task blocks the official before/after claim.

### Task C4: Validate the Phase 2 Compose stack

**Files:** `compose.yaml`, `compose.phase2.yaml`, `monitoring/postgres/init/01-pg-stat-statements.sql`, `monitoring/postgres/init/02-replication.sh`.

- [ ] Generate/export a local `JWT_SECRET` of at least 32 bytes without writing it to tracked files.
- [ ] Start the stack with the documented Compose command and wait for dependencies.
- [ ] Check the actual merged Compose service list; verify each configured healthcheck and confirm remaining services are running. The current overlay includes more than the original 11-container count, so use service health/status rather than trusting that stale count.
- [ ] Inspect `app` and `app2` startup logs for `ERROR` and confirm both expose application health.
- [ ] Confirm the primary database has no host-published port in the Phase 2 overlay and `pg_stat_statements` is available.
- [ ] Save Compose service status and relevant startup-log excerpts in the run evidence.

**Acceptance:** all expected services are healthy or running according to their healthcheck contract; both apps start without errors; primary DB and exporters are reachable on the Compose network.

### Task C5: Measure and select the Dutch flash-sale path

**Files:** `RedisDutchPurchaseGate.kt`, `RedisDutchPurchaseQueue.kt`, `AuctionCommandService.kt`, `DefaultDutchPurchaseProcessor.kt`, `compose.phase2.yaml`, `bench/k6/baseline.js`.

- [ ] Run the same `dutch_flash` case with the direct Phase 1 path, Redis gate enabled/queue disabled, and Redis Streams queue enabled/gate disabled.
- [ ] For each mode, record successful buys, conflicts, other responses/timeouts, read p95/p99 during the flash, buy p95/p99, dropped iterations, and database update volume.
- [ ] Confirm exactly one buyer succeeds and 499 receive conflict for the single-auction/500-buyer scenario; classify 503/timeouts separately.
- [ ] Confirm the gate-rejected counter is emitted in gate mode and the queue does not accidentally bypass the database conditional purchase/version check.
- [ ] Compare each result to C5 targets: one 200, 499 conflicts, read p95 below 50 ms, and losers' p95 below 20 ms where queue mode is evaluated.
- [ ] Choose the accepted default based on the measured results; document Redis failure behavior and the alternative pattern's trade-offs. Keep Compose's defaults explicit and aligned with the chosen result.

**Acceptance:** reproducible raw results support the chosen mode and meet the required correctness/latency targets. If a target fails, tune/repair and repeat before marking C5 complete.

### Task C6: Verify Redis fallback and circuit breaker

**Files:** `src/main/kotlin/example/kronyka/infrastructure/resilience/ResilientCall.kt`, Redis call sites, `bench/scripts/availability.sh`, Grafana circuit panel.

- [ ] Confirm `slowCallDurationThreshold` remains 200 ms and the documentation matches the configured value.
- [ ] Audit every Redis interaction used by gate, queue, cache invalidation, and outbox publish; verify optional Redis calls use `ResilientCall` or document any deliberate exception and its fallback.
- [ ] Start with the circuit-breaker toggle enabled, generate Redis calls, stop Redis, and continue the read workload.
- [ ] Verify the request failure ratio remains approximately zero for supported fallback paths and that Redis fallback counters increase.
- [ ] Verify the circuit metric/panel moves from closed (0) to open (2) and returns to closed (0) after Redis is restored; retain the time-series or screenshots.

**Acceptance:** configured threshold matches 200 ms; Redis outage produces the documented fallback; metric evidence demonstrates open and recovery states.

### Task C7: Validate Prometheus, alerts, and dashboard

**Files:** `build.gradle.kts`, `application.yaml`, `SecurityConfig.kt`, `MetricNames.kt`, `monitoring/prometheus/prometheus.yml`, `monitoring/prometheus/rules/kronyka.rules.yml`, `monitoring/grafana/dashboards/kronyka.json`.

- [ ] Run `promtool check rules` against `monitoring/prometheus/rules/kronyka.rules.yml`; resolve all parse/semantic errors.
- [ ] Open Prometheus targets and confirm the Kronyka app instances, PostgreSQL exporter, and Redis exporter are up (four scrape targets across the configured jobs).
- [ ] Open Prometheus rules and confirm every required recording/alert rule is loaded and healthy.
- [ ] Confirm `/actuator/prometheus` is reachable from the internal monitoring network and blocked by the public gateway path.
- [ ] With the outbox toggle enabled, confirm `kronyka_outbox_pending` is present and changes when pending rows are created/relayed; update the stale Task C note accordingly.
- [ ] Confirm the dashboard loads all panels and displays representative HTTP, DB, Redis, cache, circuit, replica, and settlement metrics.
- [ ] Capture a baseline dashboard and a Phase 2 dashboard for the report.

**Acceptance:** targets and rules are healthy, required application metrics are visible, and dashboard evidence is saved.

### Task C8: Run availability/fault-injection scenarios

**Files:** `bench/scripts/availability.sh`, `bench/scripts/run_k6.sh`, `bench/scripts/summarize.py`.

- [ ] Start the full Phase 2 stack and run the documented 200 req/s read workload through the gateway.
- [ ] Execute each fault as its own run: stop `app2`, stop Redis, stop the read replica, and restart the primary database.
- [ ] Record exact fault injection and restoration timestamps; measure request failure ratio, p95/p99, and time to recover for each run.
- [ ] Confirm losing `app2`, Redis, or replica causes near-zero request failures under the specified workload; confirm primary restart causes a short interruption followed by recovery.
- [ ] Save the raw run JSON and a table in `bench/results/availability_phase2.md`.
- [ ] Verify Prometheus alerts for the simulated conditions transition through pending/firing/resolved where the configured alert semantics allow it; save screenshots or exported state.

**Acceptance:** every fault has a reproducible result row with error rate, latency, recovery time, and associated monitoring evidence.

### Task C9: Produce the before/after report

**Inputs:** C1–C8 evidence; `phase2-baseline-and-plan.md`; PostgreSQL query snapshots.

- [ ] Run the full C1 suite against the final Phase 2 configuration and save its JSON with commit/configuration metadata. Triage the current unproven 73/90 snapshot; the final run must state exact pass/fail counts and explain remaining failures.
- [ ] Run the full k6 matrix with `REPEAT=3 TAG=phase2` on the same Kaggle environment, seed size, and CPU/RAM limits as C3.
- [ ] Create `docs/phase2/REPORT.md` with before/after p95/p99, req/s, failures, dropped iterations, Dutch 200/409 outcomes, app/DB CPU at saturation, and availability recovery results.
- [ ] Include `pg_stat_statements` evidence showing query changes and Grafana evidence explaining observed improvements.
- [ ] Describe trade-offs and rejected alternatives, including keyset/cache staleness, read-replica lag, Dutch gate versus queue, and Redis outage fallback.
- [ ] Link raw JSON, summaries, environment metadata, and screenshots from the report.

**Acceptance:** a reviewer can trace every summary row to a raw result and environment, and the report makes no unsupported performance or availability claim.

### Task C10: Verify streaming read-replica behavior

**Files:** `compose.phase2.yaml`, `monitoring/postgres/replica/entrypoint.sh`, `ReadReplicaRouting.kt`, `AuctionQueryService.kt`, `bench/scripts/availability.sh`.

- [ ] Start the primary and replica from clean volumes and wait for replication initialization.
- [ ] Query the primary's `pg_stat_replication`; confirm the replica application is in `streaming` state.
- [ ] Write a known test record on primary and verify it appears on the replica; measure replication lag.
- [ ] With `KRONYKA_FEATURE_READ_REPLICA=true`, confirm list/detail reads use the replica while Dutch price, purchases, commits/reveals, settlement, and authentication use primary as specified.
- [ ] Stop the replica and run read traffic; confirm routing falls back to primary and the replica-up metric/alert reflects the failure.
- [ ] Save the SQL output, lag evidence, and `kill_replica` availability result.

**Acceptance:** streaming replication is observed; read routing matches the contract; replica loss does not increase read errors under the target load.

## Final Completion Gate

- [ ] C1–C10 acceptance evidence is present or any unmet target is clearly marked with a measured explanation and owner.
- [ ] Official baseline and Phase 2 measurements use matching environment/data/workloads and `REPEAT=3`.
- [ ] Functional suite result is from the final commit/configuration and all failures are triaged; do not substitute an old `suite-result.json` without provenance.
- [ ] Compose status, Prometheus targets/rules, Redis fallback, Dutch flash, availability faults, and replica streaming have retained evidence.
- [ ] `docs/phase2/REPORT.md` links every result artifact and states the remaining limitations honestly.
- [ ] Update `phase2-task-C.md`, `bench/kaggle/README.md`, and `docs/phase2/RUNBOOK.md` to remove stale claims (C5 queue status, C6 200/500 ms, C7 outbox gauge, and container count).
