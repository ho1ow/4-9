#!/usr/bin/env bash
# Measurement for improvements 1 (WAF latency) and 2 (Dutch flash) on the 12-vCPU VM.
# CPU isolation: app 0-3, postgres 4-5, redis/gateway/waf/others 6-7, k6 8-11.
set -x
cd ~/4-9
export JWT_SECRET=$(cat ~/.kronyka_jwt) K6_CPUSET=8-11
C="docker compose -p kronyka-p2 -f compose.yaml -f compose.phase2.yaml"
REPEAT=${REPEAT:-2}
pin() {
  docker update --cpus 0 --cpuset-cpus 0-3 kronyka-app >/dev/null
  docker update --cpus 0 --cpuset-cpus 4-5 kronyka-postgres >/dev/null
  for c in kronyka-app-2 kronyka-postgres-replica kronyka-redis kronyka-gateway kronyka-waf kronyka-prometheus kronyka-grafana kronyka-postgres-exporter kronyka-redis-exporter; do
    docker update --cpus 0 --cpuset-cpus 6-7 $c >/dev/null 2>&1; done
}
SERVER_PORT=8888 $C up -d --build --wait
pin
python3 -I bench/seed/seed.py 5000 http://localhost:8888
cd bench
# ---------- 2. Dutch flash: path x accept-count (direct to app 1, replica off)
for acc in 100 1000; do
  for path in none gate queue; do
    gate=false; queue=false
    [ $path = gate ] && gate=true; [ $path = queue ] && queue=true
    (cd .. && KRONYKA_FEATURE_READ_REPLICA=false KRONYKA_FEATURE_DUTCH_GATE=$gate KRONYKA_FEATURE_DUTCH_QUEUE=$queue \
       SERVER_TOMCAT_ACCEPT_COUNT=$acc SERVER_PORT=8888 $C up -d --wait app)
    pin
    scripts/run_k6.sh _warmup SCEN=read RATE=200 USERS=20 DURATION=20s
    for i in $(seq 1 $REPEAT); do
      before=$(scripts/db_snapshot.sh)
      scripts/run_k6.sh "vmd_${path}_acc${acc}_r$i" SCEN=dutch_flash USERS=500 DURATION=40s
      after=$(scripts/db_snapshot.sh)
      echo "DB vmd_${path}_acc${acc}_r$i before=[$before] after=[$after]"
    done
  done
done
# ---------- 1. WAF overhead: read 400 req/s through gateway / WAF without keepalive / WAF with keepalive
(cd .. && SERVER_PORT=8888 $C up -d --wait); pin
scripts/run_k6.sh _warmup SCEN=read RATE=200 USERS=20 DURATION=20s BASE_URL=http://localhost:8000/api
for i in $(seq 1 $REPEAT); do
  scripts/run_k6.sh "vmw_gateway_r$i" SCEN=read RATE=400 USERS=20 BASE_URL=http://localhost:8000/api
done
(cd .. && WAF_BACKEND=http://gateway:80 SERVER_PORT=8888 $C up -d --wait waf); pin
for i in $(seq 1 $REPEAT); do
  scripts/run_k6.sh "vmw_waf_nokeepalive_r$i" SCEN=read RATE=400 USERS=20 BASE_URL=http://localhost:8001/api
done
(cd .. && SERVER_PORT=8888 $C up -d --wait waf); pin
for i in $(seq 1 $REPEAT); do
  scripts/run_k6.sh "vmw_waf_keepalive_r$i" SCEN=read RATE=400 USERS=20 BASE_URL=http://localhost:8001/api
done
python3 -I scripts/summarize.py vmd_
python3 -I scripts/summarize.py vmw_
echo ALL_DONE
