#!/usr/bin/env bash
# Run one k6 scenario in Docker and store the summary in bench/results/.
# usage (from bench/): scripts/run_k6.sh <label> SCEN=read RATE=600 [USERS=20] [BASE_URL=http://localhost:8888/api]
#   SCEN = read | login | mixed_auth | dutch_flash | commit
set -euo pipefail
label=$1; shift
envs=(); for kv in "$@"; do envs+=(-e "$kv"); done
docker run --rm --network host ${K6_CPUSET:+--cpuset-cpus "$K6_CPUSET"} -v "$PWD":/bench -w /bench grafana/k6 run -q "${envs[@]}" \
  --summary-export "/bench/results/$label.json" k6/baseline.js > "results/$label.log" 2>&1
echo "done $label"
