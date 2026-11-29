#!/usr/bin/env bash
# Round 2: (1) WAF with read exclusions, (2) DB statements per Dutch path (flash only, no background reads).
set -x
cd ~/4-9
export JWT_SECRET=$(cat ~/.kronyka_jwt) K6_CPUSET=8-11
C="docker compose -p kronyka-p2 -f compose.yaml -f compose.phase2.yaml"
pin() {
  docker update --cpus 0 --cpuset-cpus 0-3 kronyka-app >/dev/null
  docker update --cpus 0 --cpuset-cpus 4-5 kronyka-postgres >/dev/null
  for c in kronyka-app-2 kronyka-postgres-replica kronyka-redis kronyka-gateway kronyka-waf kronyka-prometheus kronyka-grafana kronyka-postgres-exporter kronyka-redis-exporter kronyka-loki kronyka-alloy kronyka-pg-backup; do
    docker update --cpus 0 --cpuset-cpus 6-7 $c >/dev/null 2>&1; done
}
psqlq() { docker exec kronyka-postgres psql -U kronyka -d kronyka -tA -F' ' -c "$1"; }
SERVER_PORT=8888 $C up -d --wait waf; pin
cd bench
python3 -I functional/waf_payloads.py | tail -1
scripts/run_k6.sh _warmup SCEN=read RATE=200 USERS=20 DURATION=20s BASE_URL=http://localhost:8001/api
for i in 1 2; do scripts/run_k6.sh "vmw2_waf_exclusions_r$i" SCEN=read RATE=400 USERS=20 BASE_URL=http://localhost:8001/api; done
scripts/run_k6.sh "vmw2_waf_exclusions_800_r1" SCEN=read RATE=800 USERS=20 BASE_URL=http://localhost:8001/api
scripts/run_k6.sh "vmw2_gateway_800_r1" SCEN=read RATE=800 USERS=20 BASE_URL=http://localhost:8000/api
cd ..
for path in none gate queue; do
  gate=false; queue=false; [ $path = gate ] && gate=true; [ $path = queue ] && queue=true
  KRONYKA_FEATURE_READ_REPLICA=false KRONYKA_FEATURE_DUTCH_GATE=$gate KRONYKA_FEATURE_DUTCH_QUEUE=$queue SERVER_PORT=8888 $C up -d --wait app; pin
  for i in 1 2; do
    psqlq "select pg_stat_statements_reset()" >/dev/null
    x0=$(psqlq "select xact_commit from pg_stat_database where datname='kronyka'")
    (cd bench && scripts/run_k6.sh "vmf_${path}_r$i" SCEN=flash_only USERS=500)
    x1=$(psqlq "select xact_commit from pg_stat_database where datname='kronyka'")
    upd=$(psqlq "select coalesce(sum(calls),0) from pg_stat_statements where query ilike 'UPDATE auction%'")
    sel=$(psqlq "select coalesce(sum(calls),0) from pg_stat_statements where query ilike 'SELECT%FROM auction WHERE auction.id%'")
    echo "DBF vmf_${path}_r$i xact=$((x1-x0)) update_auction=$upd select_auction_by_id=$sel"
  done
done
(cd bench && python3 -I scripts/summarize.py vmw2_ && python3 -I scripts/summarize.py vmf_)
echo ALL_DONE
