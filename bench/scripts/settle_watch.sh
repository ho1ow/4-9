#!/usr/bin/env bash
# Seeds M auctions ending in T seconds and reports how long the scheduler(s) take to settle them all.
# usage: settle_watch.sh <label> [M=2000] [T=15]
set -euo pipefail
LABEL=$1; M=${2:-2000}; T=${3:-15}
cd "$(dirname "$0")"
docker exec kronyka-postgres psql -U kronyka -d kronyka -tAc "delete from vickreybid where auction_id in (select id from auction where title like 'SETTLE-%'); delete from auction where title like 'SETTLE-%';" >/dev/null 2>&1 || true
./vickrey_sql.sh seed_settle "$M" "$T"
end=$(( $(date +%s%N) / 1000000 + T * 1000 ))
first=""; last=""
while true; do
  read -r remaining settled < <(./vickrey_sql.sh settle_progress)
  nowms=$(( $(date +%s%N) / 1000000 ))
  [ -z "$first" ] && [ "$settled" -gt 0 ] && first=$nowms
  if [ "$remaining" -eq 0 ]; then last=$nowms; break; fi
  [ $(( nowms - end )) -gt 300000 ] && { echo "$LABEL: TIMEOUT remaining=$remaining"; exit 1; }
  sleep 0.2
done
if [ "$(docker exec kronyka-postgres psql -U kronyka -d kronyka -tAc "select to_regclass('outbox') is not null")" = "t" ]; then
  dup=$(docker exec kronyka-postgres psql -U kronyka -d kronyka -tAc "select count(*) - count(distinct auction_id) from outbox o join auction a on a.id = o.auction_id where a.title like 'SETTLE-%' and o.event_type = 'AuctionSettled'")
else
  dup="n/a (no outbox in Phase 1)"
fi
wrong=$(docker exec kronyka-postgres psql -U kronyka -d kronyka -tAc "select count(*) from auction where title like 'SETTLE-%' and (final_price is distinct from 300)")
echo "$LABEL: $M auctions settled; first after $(( (first - end) ))ms, all after $(( (last - end) ))ms from reveal_end; processing span $(( last - first ))ms; duplicate events=$dup; wrong price=$wrong"
