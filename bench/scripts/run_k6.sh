#!/usr/bin/env bash
# Run one k6 scenario and store its summary in bench/results/.
# usage (from bench/): scripts/run_k6.sh <label> SCEN=read RATE=600 [USERS=20] [BASE_URL=http://localhost:8888/api]
#   SCEN = read | login | mixed_auth | dutch_flash | commit
# K6_RUNTIME=auto selects native k6 when installed, otherwise Docker. Set K6_RUNTIME=native|docker to override.
set -euo pipefail
label=$1; shift
mkdir -p results
docker_envs=()
native_envs=()
for kv in "$@"; do
  docker_envs+=(-e "$kv")
  native_envs+=(--env "$kv")
done

runtime=${K6_RUNTIME:-auto}
if [[ "$runtime" == auto ]]; then
  if command -v k6 >/dev/null 2>&1; then runtime=native; else runtime=docker; fi
fi

case "$runtime" in
  native)
    command -v k6 >/dev/null 2>&1 || { echo "K6_RUNTIME=native requested, but k6 is not installed" >&2; exit 127; }
    k6 run -q "${native_envs[@]}" --summary-export "$PWD/results/$label.json" k6/baseline.js \
      > "results/$label.log" 2>&1
    ;;
  docker)
    docker_args=()
    if [[ -n "${K6_CPUSET:-}" ]]; then docker_args+=(--cpuset-cpus "$K6_CPUSET"); fi
    docker run --rm --network host "${docker_args[@]}" -v "$PWD":/bench -w /bench grafana/k6 run -q "${docker_envs[@]}" \
      --summary-export "/bench/results/$label.json" k6/baseline.js > "results/$label.log" 2>&1
    ;;
  *) echo "Unknown K6_RUNTIME='$runtime' (expected auto, native, or docker)" >&2; exit 2 ;;
esac
echo "done $label"
