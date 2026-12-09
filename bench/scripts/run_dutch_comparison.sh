#!/usr/bin/env bash
# C5: repeat one 500-buyer Dutch flash sale against the currently selected app path.
# usage (from bench/): MODE=direct|gate|queue [TAG=c5_gate] [REPEAT=3] scripts/run_dutch_comparison.sh
set -euo pipefail

MODE=${MODE:?Set MODE to direct, gate, or queue}
case "$MODE" in
  direct) expected_gate=false; expected_queue=false ;;
  gate) expected_gate=true; expected_queue=false ;;
  queue) expected_gate=false; expected_queue=true ;;
  *) echo "MODE must be direct, gate, or queue" >&2; exit 2 ;;
esac

TAG=${TAG:-c5_${MODE}}
REPEAT=${REPEAT:-3}
BASE_URL=${BASE_URL:-http://localhost:8000/api}
SETUP_BASE_URL=${SETUP_BASE_URL:-http://localhost:8888/api}
if ! [[ "$REPEAT" =~ ^[1-9][0-9]*$ ]]; then echo "REPEAT must be a positive integer" >&2; exit 2; fi

for container in kronyka-app kronyka-app-2; do
  env_dump=$(docker inspect --format='{{range .Config.Env}}{{println .}}{{end}}' "$container")
  if ! grep -Fxq "KRONYKA_FEATURE_DUTCH_GATE=$expected_gate" <<< "$env_dump"; then
    echo "$container is not configured for MODE=$MODE (Dutch gate toggle mismatch)" >&2
    exit 3
  fi
  if ! grep -Fxq "KRONYKA_FEATURE_DUTCH_QUEUE=$expected_queue" <<< "$env_dump"; then
    echo "$container is not configured for MODE=$MODE (Dutch queue toggle mismatch)" >&2
    exit 3
  fi
done

mkdir -p results
for repeat in $(seq 1 "$REPEAT"); do
  bash scripts/run_k6.sh "${TAG}_r${repeat}" SCEN=dutch_flash USERS=500 DURATION=40s \
    "BASE_URL=$BASE_URL" "SETUP_BASE_URL=$SETUP_BASE_URL"
done

python3 -I scripts/summarize.py "$TAG"
MODE="$MODE" REPEAT="$REPEAT" TAG="$TAG" BASE_URL="$BASE_URL" SETUP_BASE_URL="$SETUP_BASE_URL" \
  KRONYKA_FEATURE_DUTCH_GATE="$expected_gate" KRONYKA_FEATURE_DUTCH_QUEUE="$expected_queue" \
  python3 -I scripts/write_metadata.py "$TAG"
