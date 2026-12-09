# Kaggle runner (owner: C, task C2)

The notebook at `bench/kaggle/phase2_benchmark.ipynb` runs a same-build, same-seed comparison on
Kaggle without Docker. The Compose stack remains the environment for C4 and C7-C10; Kaggle measures
the application/database benchmark path and does not validate multi-instance or replica behavior.

## Run

1. Check out or upload this repository into `/kaggle/working` so `bench/kaggle/setup_kaggle.sh` is
   available from the notebook's current directory.
2. Open and run `phase2_benchmark.ipynb` from top to bottom. Enable notebook internet access because
   the setup cell installs packages from PGDG, Adoptium, and k6 repositories.
3. The notebook builds the jar once, resets the database between phases, seeds 50,000 auctions for
   each phase, and starts the same jar with Phase 2 toggles off and then on.
4. It writes environment fingerprints, per-run metadata, raw k6 JSON, summaries, application logs,
   warm-up manifests, per-scenario timing events, CPU/RAM time series and peak summaries, and
   separate after-seed and after-benchmark `pg_stat_statements` snapshots under a unique
   `/kaggle/working/kronyka-phase2-results/<run-id>/` directory.

The Login scenario summary includes counts for HTTP 200, 429, 503, and other responses. The
notebook validates that one baseline and one Phase 2 run belong to the same run ID, commit, and
seed. Restart the Kaggle kernel for a new paired run; a phase cannot be run twice in one kernel.

The k6 runner selects the native `k6` executable in Kaggle. On local Compose runs it can use Docker
when native k6 is not installed; set `K6_RUNTIME=native` or `K6_RUNTIME=docker` to force a mode.

Before accepting official numbers, confirm `java-version.txt` reports Temurin 25.0.5.1 or newer and
that each phase's metadata identifies the same Kaggle environment and 50,000-auction seed.
