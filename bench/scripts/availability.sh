#!/usr/bin/env bash
# C8: availability tests against the Phase 2 stack (through the gateway).
# For each fault: 40 s of read load at RATE req/s; the fault is injected at t=10 s and repaired at t=25 s.
# usage (from bench/): [RATE=200] scripts/availability.sh
set -uo pipefail
RATE=${RATE:-200}
BASE="BASE_URL=${BASE_URL:-http://localhost:8000/api}"
fault() {  # name, break-cmd, repair-cmd
  local name=$1 brk=$2 fix=$3
  ( sleep 10; eval "$brk"; echo "[$name] fault injected"; sleep 15; eval "$fix"; echo "[$name] repaired" ) &
  scripts/run_k6.sh "avail_${name}" SCEN=read RATE="$RATE" USERS=20 DURATION=40s "$BASE"
  wait
  sleep 10
}
fault kill_app2      "docker kill kronyka-app-2 >/dev/null"            "docker start kronyka-app-2 >/dev/null"
fault kill_redis     "docker kill kronyka-redis >/dev/null"            "docker start kronyka-redis >/dev/null"
fault kill_replica   "docker kill kronyka-postgres-replica >/dev/null" "docker start kronyka-postgres-replica >/dev/null"
fault restart_primary "docker restart -t 0 kronyka-postgres >/dev/null" "true"
python3 -I scripts/summarize.py avail_
