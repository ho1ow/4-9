#!/usr/bin/env bash
# Full baseline/after run used for the Phase 2 report (owner: C, task C1/C9).
# usage (from bench/): scripts/run_baseline.sh [BASE_URL=http://localhost:8888/api]
set -euo pipefail
base=${1:-BASE_URL=http://localhost:8888/api}
for r in 200 400 600 1000; do scripts/run_k6.sh "read_$r" SCEN=read RATE=$r USERS=20 "$base"; done
for r in 20 40; do scripts/run_k6.sh "login_$r" SCEN=login RATE=$r USERS=100 "$base"; done
scripts/run_k6.sh read_300_alone SCEN=read RATE=300 USERS=20 "$base"
scripts/run_k6.sh mixed_read300_login40 SCEN=mixed_auth RATE=40 USERS=100 "$base"
scripts/run_k6.sh dutch_flash_500 SCEN=dutch_flash USERS=500 DURATION=40s "$base"
scripts/run_k6.sh commit_300 SCEN=commit RATE=300 USERS=100 "$base"
python3 -I scripts/summarize.py
