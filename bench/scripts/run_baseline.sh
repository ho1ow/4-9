#!/usr/bin/env bash
# Full measurement set used in the report (owner: C, tasks C1/C9).
# usage (from bench/): [REPEAT=3] [BASE_URL=http://localhost:8888/api] [TAG=phase1] scripts/run_baseline.sh
# - one warm-up run (discarded), then every scenario REPEAT times; summarize.py reports medians.
set -euo pipefail
REPEAT=${REPEAT:-3}
if ! [[ "$REPEAT" =~ ^[1-9][0-9]*$ ]]; then echo "REPEAT must be a positive integer" >&2; exit 2; fi
BASE_URL=${BASE_URL:-http://localhost:8888/api}
SETUP_BASE_URL=${SETUP_BASE_URL:-http://localhost:8888/api}
BASE=("BASE_URL=$BASE_URL" "SETUP_BASE_URL=$SETUP_BASE_URL")
TAG=${TAG:-run}
RUN_STARTED_AT=$(date -u +%Y-%m-%dT%H:%M:%SZ)
scripts/run_k6.sh "_warmup" SCEN=read RATE=200 USERS=20 DURATION=30s "${BASE[@]}"
rm -f results/_warmup.*
for i in $(seq 1 "$REPEAT"); do
  for r in 200 400 600 1000; do scripts/run_k6.sh "${TAG}_read_${r}_r$i" SCEN=read RATE=$r USERS=20 "${BASE[@]}"; done
  for r in 20 40; do scripts/run_k6.sh "${TAG}_login_${r}_r$i" SCEN=login RATE=$r USERS=100 "${BASE[@]}"; done
  scripts/run_k6.sh "${TAG}_read300_alone_r$i" SCEN=read RATE=300 USERS=20 "${BASE[@]}"
  scripts/run_k6.sh "${TAG}_read300_login40_r$i" SCEN=mixed_auth RATE=40 USERS=100 "${BASE[@]}"
  scripts/run_k6.sh "${TAG}_dutch_flash_r$i" SCEN=dutch_flash USERS=500 DURATION=40s "${BASE[@]}"
  scripts/run_k6.sh "${TAG}_commit_300_r$i" SCEN=commit RATE=300 USERS=100 "${BASE[@]}"
done
python3 -I scripts/summarize.py "$TAG"
RUN_STARTED_AT="$RUN_STARTED_AT" REPEAT="$REPEAT" TAG="$TAG" BASE_URL="$BASE_URL" SETUP_BASE_URL="$SETUP_BASE_URL" \
  python3 -I scripts/write_metadata.py "$TAG"
