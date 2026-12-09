#!/usr/bin/env bash
# C8: inject one fault at a time while k6 and a lightweight recovery probe read through the gateway.
# usage (from bench/): [RATE=200] [TAG=phase2] scripts/availability.sh
set -euo pipefail

RATE=${RATE:-200}
TAG=${TAG:-phase2}
BASE_URL=${BASE_URL:-http://localhost:8000/api}
DURATION_SECONDS=${DURATION_SECONDS:-40}
BASE=("BASE_URL=$BASE_URL" "SETUP_BASE_URL=${SETUP_BASE_URL:-http://localhost:8888/api}")
mkdir -p results

inject_fault() {
  local name=$1 action=$2 container=$3
  local events="results/${TAG}_avail_${name}_events.csv"
  local probe="results/${TAG}_avail_${name}_probe.csv"
  local label="${TAG}_avail_${name}"
  printf 'event,timestamp_utc\n' > "$events"

  (
    sleep 10
    printf 'fault_injected,%s\n' "$(date -u +%Y-%m-%dT%H:%M:%S.%3NZ)" >> "$events"
    if [[ "$action" == kill ]]; then
      docker kill "$container" >/dev/null
      sleep 15
      docker start "$container" >/dev/null
      printf 'fault_restored,%s\n' "$(date -u +%Y-%m-%dT%H:%M:%S.%3NZ)" >> "$events"
    else
      docker restart -t 0 "$container" >/dev/null
      printf 'fault_restored,%s\n' "$(date -u +%Y-%m-%dT%H:%M:%S.%3NZ)" >> "$events"
    fi
  ) &
  local fault_pid=$!

  bash scripts/probe_recovery.sh "$BASE_URL/auctions?page=0&size=1" "$DURATION_SECONDS" "$probe" &
  local probe_pid=$!

  if bash scripts/run_k6.sh "$label" SCEN=read RATE="$RATE" USERS=20 DURATION="${DURATION_SECONDS}s" "${BASE[@]}"; then
    wait "$fault_pid"
    wait "$probe_pid"
  else
    local status=$?
    kill "$fault_pid" "$probe_pid" 2>/dev/null || true
    wait "$fault_pid" "$probe_pid" 2>/dev/null || true
    return "$status"
  fi
}

inject_fault kill_app2 kill kronyka-app-2
sleep 5
inject_fault kill_redis kill kronyka-redis
sleep 5
inject_fault kill_replica kill kronyka-postgres-replica
sleep 5
inject_fault restart_primary restart kronyka-postgres

python3 -I scripts/summarize.py "${TAG}_avail_"
python3 -I scripts/summarize_availability.py "$TAG"
