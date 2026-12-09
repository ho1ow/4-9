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
mkdir -p results
WARMUP_STARTED_AT=$(date -u +%Y-%m-%dT%H:%M:%SZ)
EVENTS_FILE="results/${TAG}_events.csv"
printf 'timestamp_utc,event,label\n' > "$EVENTS_FILE"
printf '%s,%s,%s\n' "$WARMUP_STARTED_AT" start _warmup >> "$EVENTS_FILE"
bash scripts/run_k6.sh "_warmup" SCEN=read RATE=200 USERS=20 DURATION=30s "${BASE[@]}"
WARMUP_FINISHED_AT=$(date -u +%Y-%m-%dT%H:%M:%SZ)
printf '%s,%s,%s\n' "$WARMUP_FINISHED_AT" end _warmup >> "$EVENTS_FILE"
rm -f results/_warmup.*
printf '{"tag":"%s","run_id":"%s","warmup_scenario":"read","warmup_started_at_utc":"%s","warmup_finished_at_utc":"%s","excluded_from_summary":true,"warmup_raw_files_removed":true,"repeat_count":%s}\n' \
  "$TAG" "${BENCH_RUN_ID:-}" "$WARMUP_STARTED_AT" "$WARMUP_FINISHED_AT" "$REPEAT" > "results/${TAG}_run_manifest.json"
run_one() {
  local label=$1; shift
  printf '%s,%s,%s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" start "$label" >> "$EVENTS_FILE"
  bash scripts/run_k6.sh "$label" "$@"
  printf '%s,%s,%s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" end "$label" >> "$EVENTS_FILE"
}
for i in $(seq 1 "$REPEAT"); do
  for r in 200 400 600 1000; do run_one "${TAG}_read_${r}_r$i" SCEN=read RATE=$r USERS=20 "${BASE[@]}"; done
  for r in 20 40; do run_one "${TAG}_login_${r}_r$i" SCEN=login RATE=$r USERS=100 "${BASE[@]}"; done
  run_one "${TAG}_read300_alone_r$i" SCEN=read RATE=300 USERS=20 "${BASE[@]}"
  run_one "${TAG}_read300_login40_r$i" SCEN=mixed_auth RATE=40 USERS=100 "${BASE[@]}"
  run_one "${TAG}_dutch_flash_r$i" SCEN=dutch_flash USERS=500 DURATION=40s "${BASE[@]}"
  run_one "${TAG}_commit_300_r$i" SCEN=commit RATE=300 USERS=100 "${BASE[@]}"
done
python3 -I scripts/summarize.py "$TAG"
RUN_STARTED_AT="$RUN_STARTED_AT" REPEAT="$REPEAT" TAG="$TAG" BASE_URL="$BASE_URL" SETUP_BASE_URL="$SETUP_BASE_URL" \
  python3 -I scripts/write_metadata.py "$TAG"
