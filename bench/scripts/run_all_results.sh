#!/usr/bin/env bash
# Runs every measurement used in the Phase 2 report, Phase 2 first, then the original Phase 1
# (12b4314), and writes all logs plus a summary into one folder.
# CPU isolation (12 vCPU host): app 0-3, postgres 4-5, other services 6-7, k6 8-11.
# usage (repo root): [REPEAT=2] bench/scripts/run_all_results.sh [out-dir]
set -uo pipefail
cd "$(dirname "$0")/../.."
ROOT=$PWD
REPEAT=${REPEAT:-2}
OUT=${1:-$ROOT/bench/results/final_$(date -u +%Y%m%dT%H%M%SZ)}
mkdir -p "$OUT"
rm -f bench/results/p1_* bench/results/p2_* bench/results/p2gw_* bench/results/p2waf_*
LOG="$OUT/run.log"
exec > >(tee -a "$LOG") 2>&1
export JWT_SECRET=${JWT_SECRET:-$(cat ~/.kronyka_jwt)}
export K6_CPUSET=8-11
C2="docker compose -p kronyka-p2 -f compose.yaml -f compose.phase2.yaml"
ORIG=${ORIG:-$HOME/4-9-orig}

step() { echo; echo "===== $(date -u +%T) $*"; }
pin() {
  docker update --cpus 0 --cpuset-cpus 0-3 kronyka-app >/dev/null 2>&1
  docker update --cpus 0 --cpuset-cpus 4-5 kronyka-postgres >/dev/null 2>&1
  for c in $(docker ps --format '{{.Names}}' | grep kronyka | grep -vE '^kronyka-app$|^kronyka-postgres$'); do
    docker update --cpus 0 --cpuset-cpus 6-7 "$c" >/dev/null 2>&1; done
}
k6matrix() {  # tag base_url
  local tag=$1 base=$2
  (cd bench && bash scripts/run_k6.sh _warmup SCEN=read RATE=200 USERS=20 DURATION=30s "BASE_URL=$base" && rm -f results/_warmup.*)
  for i in $(seq 1 "$REPEAT"); do
    for r in 200 400 600 1000; do (cd bench && bash scripts/run_k6.sh "${tag}_read_${r}_r$i" SCEN=read RATE=$r USERS=20 "BASE_URL=$base"); done
    for r in 20 40; do (cd bench && bash scripts/run_k6.sh "${tag}_login_${r}_r$i" SCEN=login RATE=$r USERS=100 "BASE_URL=$base"); done
    (cd bench && bash scripts/run_k6.sh "${tag}_read300_login40_r$i" SCEN=mixed_auth RATE=40 USERS=100 "BASE_URL=$base")
    (cd bench && bash scripts/run_k6.sh "${tag}_dutch_flash_r$i" SCEN=flash_only USERS=500 "BASE_URL=$base")
    (cd bench && bash scripts/run_k6.sh "${tag}_commit_1000_r$i" SCEN=commit RATE=1000 USERS=100 "BASE_URL=$base")
    (cd bench && bash scripts/run_k6.sh "${tag}_reveal_burst_r$i" SCEN=reveal_burst USERS=500 "BASE_URL=$base")
  done
  local A; A=$(bench/scripts/vickrey_sql.sh big_bids 5000)
  (cd bench && bash scripts/run_k6.sh "${tag}_detail5000_1000_r1" SCEN=detail_hot RATE=1000 USERS=5 "AUCTION_ID=$A" "BASE_URL=$base")
  (cd bench && bash scripts/run_k6.sh "${tag}_price_1000_r1" SCEN=price RATE=1000 USERS=5 "BASE_URL=$base")
}

# ======================================================== Phase 2
step "Phase 2: commit $(git rev-parse --short HEAD), host $(hostname), $(nproc) vCPU"
lscpu | grep -E "Model name|^CPU\(s\)" | tee "$OUT/host.txt"
$C2 down -v >/dev/null 2>&1
SERVER_PORT=8888 $C2 up -d --build --wait >"$OUT/p2_compose_up.log" 2>&1; echo "compose up exit=$?"
pin
python3 -I bench/seed/seed.py 5000 http://localhost:8888 | tee "$OUT/p2_seed.txt"

step "Gradle tests (H2) + PostgreSQL race tests"
if [ -x ~/kt.sh ]; then ~/kt.sh all | tee "$OUT/p2_gradle_tests.txt"; ~/kt.sh race | tee "$OUT/p2_race_tests.txt"; fi

step "Functional / security suite"
(cd bench && python3 -I functional/suite.py http://localhost:8888 results/final_suite_p2.json) > "$OUT/p2_suite_direct.txt" 2>&1
(cd bench && SETUP_URL=http://localhost:8888 python3 -I functional/suite.py http://localhost:8000 results/final_suite_p2_gw.json) > "$OUT/p2_suite_gateway.txt" 2>&1
(cd bench && python3 -I functional/waf_payloads.py) > "$OUT/p2_waf_payloads.txt" 2>&1
(cd bench && python3 -I functional/staleness_check.py 5) > "$OUT/p2_price_staleness.txt" 2>&1
(cd bench && python3 -I functional/sse_check.py 200 http://localhost:8888 http://localhost:8888) > "$OUT/p2_sse.txt" 2>&1
grep -h "TỔNG  \|Attacks blocked\|SOLD visible\|clients=" "$OUT"/p2_suite_*.txt "$OUT"/p2_waf_payloads.txt "$OUT"/p2_price_staleness.txt "$OUT"/p2_sse.txt

step "k6 matrix Phase 2 (direct to app 1, REPEAT=$REPEAT)"
k6matrix p2 http://localhost:8888/api
step "k6 read through gateway and WAF"
(cd bench && bash scripts/run_k6.sh p2gw_read_1000_r1 SCEN=read RATE=1000 USERS=20 BASE_URL=http://localhost:8000/api)
(cd bench && bash scripts/run_k6.sh p2waf_read_800_r1 SCEN=read RATE=800 USERS=20 BASE_URL=http://localhost:8001/api)

step "Settlement throughput (2000 auctions)"
bench/scripts/settle_watch.sh "p2 2 instances + SKIP LOCKED" 2000 15 | tee "$OUT/p2_settle.txt"

step "C10 replica evidence"
bench/scripts/c10_evidence.sh "$OUT/c10" >/dev/null 2>&1; cp "$OUT/c10/c10_evidence.txt" "$OUT/p2_c10.txt" 2>/dev/null; cat "$OUT/p2_c10.txt"

step "Availability (kill app2 / redis / replica / restart primary)"
(cd bench && RATE=200 bash scripts/availability.sh) > "$OUT/p2_availability.txt" 2>&1; tail -12 "$OUT/p2_availability.txt"

# ======================================================== Phase 1 (original)
step "Phase 1: original 12b4314"
$C2 down >/dev/null 2>&1
git worktree prune
if ! git -C "$ORIG" rev-parse >/dev/null 2>&1; then rm -rf "$ORIG"; git worktree add -f "$ORIG" 12b4314; fi
(cd "$ORIG" && docker compose -p kronyka-orig down -v >/dev/null 2>&1; SERVER_PORT=8888 docker compose -p kronyka-orig up -d --build --wait) >"$OUT/p1_compose_up.log" 2>&1; echo "compose up exit=$?"
pin
python3 -I bench/seed/seed.py 5000 http://localhost:8888 | tee "$OUT/p1_seed.txt"
(cd bench && python3 -I functional/suite.py http://localhost:8888 results/final_suite_p1.json) > "$OUT/p1_suite_direct.txt" 2>&1
grep -h "TỔNG  " "$OUT/p1_suite_direct.txt"
step "k6 matrix Phase 1 (REPEAT=$REPEAT)"
k6matrix p1 http://localhost:8888/api
step "Settlement throughput Phase 1"
bench/scripts/settle_watch.sh "p1 original 1 instance" 2000 15 | tee "$OUT/p1_settle.txt"
(cd "$ORIG" && docker compose -p kronyka-orig down -v) >/dev/null 2>&1

# ======================================================== restore + summary
step "Restore Phase 2 stack"
SERVER_PORT=8888 $C2 up -d --wait >/dev/null 2>&1; echo "restored exit=$?"
(cd bench && python3 -I scripts/summarize.py p2_ && python3 -I scripts/summarize.py p1_ \
  && python3 -I scripts/summarize.py p2gw_ && python3 -I scripts/summarize.py p2waf_) > "$OUT/k6_summary.md" 2>&1
cp bench/results/p1_*.json bench/results/p2_*.json bench/results/p2gw_* bench/results/p2waf_* "$OUT/" 2>/dev/null
cat "$OUT/k6_summary.md"
echo "ALL_DONE -> $OUT"
