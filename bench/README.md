# Benchmark & regression kit (owner: C)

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
