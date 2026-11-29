#!/usr/bin/env bash
# Vickrey measurements on the VM: Phase 2 stack first, then the original Phase 1 (main@12b4314).
# CPU isolation: app 0-3, postgres 4-5, everything else 6-7, k6 8-11.
set -x
export K6_CPUSET=8-11
P2=~/4-9; P1=~/4-9-orig
export JWT_SECRET=$(cat ~/.kronyka_jwt)
C2="docker compose -p kronyka-p2 -f compose.yaml -f compose.phase2.yaml"
pin() {
  docker update --cpus 0 --cpuset-cpus 0-3 kronyka-app >/dev/null
  docker update --cpus 0 --cpuset-cpus 4-5 kronyka-postgres >/dev/null
  for c in $(docker ps --format '{{.Names}}' | grep kronyka | grep -vE '^kronyka-app$|^kronyka-postgres$'); do
    docker update --cpus 0 --cpuset-cpus 6-7 $c >/dev/null 2>&1; done
}
measure() {  # $1 = tag
  local tag=$1
  cd $P2/bench
  scripts/run_k6.sh _warmup SCEN=read RATE=200 USERS=20 DURATION=20s
  for r in 300 600 1000; do scripts/run_k6.sh "${tag}_commit_${r}_r1" SCEN=commit RATE=$r USERS=100; done
  scripts/run_k6.sh "${tag}_reveal_burst_r1" SCEN=reveal_burst USERS=500
  A=$(scripts/vickrey_sql.sh big_bids 5000)
  for r in 300 1000; do scripts/run_k6.sh "${tag}_detail5000_${r}_r1" SCEN=detail_hot RATE=$r USERS=5 AUCTION_ID=$A; done
}
# ---------------- Phase 2
cd $P2 && SERVER_PORT=8888 $C2 up -d --wait; pin
measure p2
cd $P2/bench
scripts/settle_watch.sh "p2 2 instances + SKIP LOCKED" 2000 15
(cd $P2 && KRONYKA_FEATURE_SETTLE_SKIP_LOCKED=false ops/rolling-restart.sh >/dev/null 2>&1); pin
scripts/settle_watch.sh "p2 2 instances, SKIP LOCKED off" 2000 15
(cd $P2 && ops/rolling-restart.sh >/dev/null 2>&1); docker stop kronyka-app-2 >/dev/null; pin
scripts/settle_watch.sh "p2 1 instance + SKIP LOCKED" 2000 15
docker start kronyka-app-2 >/dev/null
# ---------------- Phase 1 (original)
cd $P2 && $C2 down
[ -d $P1 ] || git -C $P2 worktree add $P1 12b4314
cd $P1 && SERVER_PORT=8888 docker compose -p kronyka-orig up -d --build --wait; pin
measure p1
cd $P2/bench && scripts/settle_watch.sh "p1 original 1 instance" 2000 15
cd $P1 && docker compose -p kronyka-orig down -v
# ---------------- restore the Phase 2 stack
cd $P2 && SERVER_PORT=8888 $C2 up -d --wait
cd $P2/bench && python3 -I scripts/summarize.py p2_ && python3 -I scripts/summarize.py p1_
echo ALL_DONE
