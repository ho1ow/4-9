# Benchmark & regression kit (owner: C)

| Path | What |
|---|---|
| `functional/suite.py` | 90 functional/security/race cases with explicit expectations. Baseline: 70 PASS / 20 FAIL. Every PR must keep the 70 PASS. |
| `seed/seed.py` | Seeds auctions through the API. |
| `k6/baseline.js` | Load scenarios (open model): `read`, `login`, `mixed_auth`, `dutch_flash`, `commit`. |
| `scripts/run_k6.sh` | Runs one scenario in Docker -> `results/<label>.json`. |
| `scripts/run_baseline.sh` | Runs the full set used in the report, then summarizes. |
| `kaggle/` | Official measurement environment (C2). |

```bash
cd bench
python3 -I functional/suite.py http://localhost:8888 results/suite.json
python3 -I seed/seed.py 5000 http://localhost:8888
scripts/run_baseline.sh
```

Local runs limit CPUs to approximate Kaggle: `docker update --cpus 4 kronyka-app && docker update --cpus 2 kronyka-postgres`.
