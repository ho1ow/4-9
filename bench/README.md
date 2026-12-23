# Benchmark & regression kit (owner: C)

## Offline comparison of saved results

Export per-run endpoint trends to CSV without contacting the application.

```bash
python bench/scripts/export_endpoint_metrics.py bench/results/kaggle_c1_c3_rerun2/phase1 bench/results/kaggle_c1_c3_rerun2/phase2 --output docs/phase2/endpoint_metrics_by_run.csv
```

Each row retains the scenario and source file. Missing statistics are blank.
These rows do not establish fixed-VU measurements and cannot fill the VU matrix.
The output file is replaced when the command is repeated.

From the repository root, generate the overall and endpoint tables from the
saved k6 exports.

```bash
python bench/scripts/compare_metrics.py bench/results/kaggle_c1_c3_rerun2/phase1 bench/results/kaggle_c1_c3_rerun2/phase2 --output docs/phase2/K6_METRICS_COMPARISON.md
```

The report uses medians of per-run statistics. HTTP request counts and latency
can include setup traffic. Check rates and HTTP failure rates have different
denominators. Missing metrics are shown as N/A. The existing exports do not
contain endpoint trends for every endpoint in the sample table.

The current read, login and commit scenarios use arrival rates. The Dutch flash
scenario uses a single iteration per virtual user. The saved runs do not establish
continuous 30-second results at fixed 20, 100, 500 and 1,000 VUs. Those rows remain
unmeasured until matching results are available for both phases. Record the
executor, actual duration, target VUs and endpoint coverage with any new results.

| Path | What |
|---|---|
| `functional/suite.py` | 90 functional/security/race cases with explicit expectations. Baseline: 70 PASS / 20 FAIL. Every PR must keep the 70 PASS. |
| `seed/seed.py` | Seeds auctions through the API. |
| `k6/baseline.js` | Load scenarios (open model): `read`, `login`, `mixed_auth`, `dutch_flash`, `commit`. |
| `scripts/run_k6.sh` | Runs native k6 when installed, otherwise Docker; writes JSON and logs under `results/`. |
| `scripts/run_baseline.sh` | Defaults to three measured repetitions after one discarded warm-up; writes summary and provenance metadata. |
| `scripts/run_dutch_comparison.sh` | Runs Dutch flash after checking both app instances' direct/gate/queue toggles. |
| `scripts/availability.sh` | Runs isolated app2, Redis, replica, and primary faults with gateway probes and a Markdown summary. |
| `kaggle/` | Kaggle setup and same-build toggle-off/on notebook for C2/C3/C9; not yet executed on Kaggle. |

```bash
cd bench
python3 -I functional/suite.py http://localhost:8888 results/suite.json
python3 -I seed/seed.py 5000 http://localhost:8888
scripts/run_baseline.sh
```

Local runs limit CPUs to approximate Kaggle: `docker update --cpus 4 kronyka-app && docker update --cpus 2 kronyka-postgres`.
