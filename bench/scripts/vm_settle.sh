#!/usr/bin/env bash
# Settlement throughput only (Phase 2 variants, then the original Phase 1).
set -x
P2=~/4-9; P1=~/4-9-orig
export JWT_SECRET=$(cat ~/.kronyka_jwt)
C2="docker compose -p kronyka-p2 -f compose.yaml -f compose.phase2.yaml"
pin() {
  docker update --cpus 0 --cpuset-cpus 0-3 kronyka-app >/dev/null
  docker update --cpus 0 --cpuset-cpus 4-5 kronyka-postgres >/dev/null
  for c in $(docker ps --format '{{.Names}}' | grep kronyka | grep -vE '^kronyka-app$|^kronyka-postgres$'); do
    docker update --cpus 0 --cpuset-cpus 6-7 $c >/dev/null 2>&1; done
}
cd $P2 && SERVER_PORT=8888 $C2 up -d --wait; pin
cd $P2/bench
scripts/settle_watch.sh "p2 2 instances + SKIP LOCKED" 2000 15
(cd $P2 && KRONYKA_FEATURE_SETTLE_SKIP_LOCKED=false ops/rolling-restart.sh >/dev/null 2>&1); pin
scripts/settle_watch.sh "p2 2 instances, SKIP LOCKED off" 2000 15
(cd $P2 && ops/rolling-restart.sh >/dev/null 2>&1); docker stop kronyka-app-2 >/dev/null; pin
scripts/settle_watch.sh "p2 1 instance + SKIP LOCKED" 2000 15
docker start kronyka-app-2 >/dev/null
cd $P2 && $C2 down
cd $P1 && SERVER_PORT=8888 docker compose -p kronyka-orig up -d --wait; pin
cd $P2/bench && scripts/settle_watch.sh "p1 original 1 instance" 2000 15
cd $P1 && docker compose -p kronyka-orig down -v
cd $P2 && SERVER_PORT=8888 $C2 up -d --wait
echo ALL_DONE
