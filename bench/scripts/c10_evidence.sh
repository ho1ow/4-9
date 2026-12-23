#!/usr/bin/env bash
# C10 evidence: streaming replication state, lag, marker propagation, read routing, failover of reads.
# usage (repo root, Phase 2 stack running with KRONYKA_FEATURE_READ_REPLICA=true): bench/scripts/c10_evidence.sh [out-dir]
set -uo pipefail
OUT=${1:-bench/results/c10_$(date -u +%Y%m%dT%H%M%SZ)}
mkdir -p "$OUT"
P="docker exec kronyka-postgres psql -U kronyka -d kronyka -tA -F |"
R="docker exec kronyka-postgres-replica psql -U kronyka -d kronyka -tA -F |"
API=${API:-http://localhost:8888/api}
{
echo "# C10 evidence $(date -u +%FT%TZ), commit $(git rev-parse --short HEAD)"
echo "## 1. pg_stat_replication on the primary (application_name|state|sync_state|replay_lag_bytes)"
$P -c "select application_name, state, sync_state, pg_wal_lsn_diff(pg_current_wal_lsn(), replay_lsn) from pg_stat_replication"
echo "## 2. replica is a hot standby (pg_is_in_recovery)"
$R -c "select pg_is_in_recovery()"
echo "## 3. marker propagation (write on primary, poll replica)"
M="c10-$(date +%s%N)"
$P -c "create table if not exists c10_marker(v text primary key, at timestamptz default now()); insert into c10_marker(v) values ('$M')" >/dev/null
start=$(date +%s%N)
until [ "$($R -c "select count(*) from c10_marker where v='$M'" 2>/dev/null)" = "1" ]; do sleep 0.01; [ $(( ($(date +%s%N)-start)/1000000 )) -gt 10000 ] && break; done
echo "marker $M visible on replica after $(( ($(date +%s%N)-start)/1000000 )) ms"
echo "## 4. read routing: transactions on each node during 500 GET /auctions"
q="select xact_commit from pg_stat_database where datname='kronyka'"
p0=$($P -c "$q"); r0=$($R -c "$q")
for i in $(seq 1 500); do curl -s -o /dev/null "$API/auctions?page=$((i%5))&size=20"; done
p1=$($P -c "$q"); r1=$($R -c "$q")
echo "primary +$((p1-p0)) xact, replica +$((r1-r0)) xact"
echo "## 5. Dutch price stays on the primary (100 GET /price)"
D=$(curl -s "$API/auctions?type=DUTCH&size=1" | python3 -c "import sys,json;i=json.load(sys.stdin)['result']['items'];print(i[0]['auction_id'] if i else '')")
if [ -n "$D" ]; then
  p0=$($P -c "$q"); r0=$($R -c "$q")
  for i in $(seq 1 100); do curl -s -o /dev/null "$API/auctions/$D/price"; done
  p1=$($P -c "$q"); r1=$($R -c "$q")
  echo "primary +$((p1-p0)) xact, replica +$((r1-r0)) xact (app-side cache may absorb some reads)"
else echo "no Dutch auction to test"; fi
echo "## 6. replica down: reads must keep working (falls back to primary)"
docker stop kronyka-postgres-replica >/dev/null
ok=0; bad=0; for i in $(seq 1 100); do c=$(curl -s -o /dev/null -w "%{http_code}" "$API/auctions?size=5"); [ "$c" = 200 ] && ok=$((ok+1)) || bad=$((bad+1)); done
echo "with replica stopped: $ok ok, $bad failed"
docker start kronyka-postgres-replica >/dev/null
sleep 8
$P -c "select application_name, state from pg_stat_replication"
} 2>&1 | tee "$OUT/c10_evidence.txt"
