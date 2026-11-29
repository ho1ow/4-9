#!/usr/bin/env bash
# Deployability: replace the app instances one at a time so the gateway always has a live upstream.
# Measured: recreating app and app2 together left no healthy upstream (gateway health check failed).
# usage (repo root, JWT_SECRET exported): ops/rolling-restart.sh [--build] [--config]
set -euo pipefail
C="docker compose -p ${PROJECT:-kronyka-p2} -f compose.yaml -f compose.phase2.yaml"
[[ " $* " == *" --build "* ]] && $C build app
for svc in app app2; do
  echo "recreating $svc"
  SERVER_PORT=${SERVER_PORT:-8888} $C up -d --no-deps --force-recreate --wait "$svc"
done
# --config: single-file bind mounts keep the old inode after an editor/rsync replaces the file, so
# recreate (not just reload) the gateway and WAF. This restarts the edge (~1-2 s of errors measured:
# 14/1302 probes), so only do it when the configuration really changed.
if [[ " $* " == *" --config "* ]]; then
  SERVER_PORT=${SERVER_PORT:-8888} $C up -d --no-deps --force-recreate --wait gateway waf
fi
echo "done"
