#!/usr/bin/env bash
# SQL fixtures for Vickrey measurements (works on the Phase 1 and the Phase 2 schema).
#   vickrey_sql.sh seed_settle <M> <seconds_until_reveal_end>  -> M auctions, 2 revealed bids each
#   vickrey_sql.sh big_bids <N>                                -> 1 auction with N committed bids, prints its id
#   vickrey_sql.sh settle_progress                             -> "<remaining> <settled>" for SETTLE-* auctions
set -euo pipefail
PSQL="docker exec -i kronyka-postgres psql -U kronyka -d kronyka -v ON_ERROR_STOP=1 -tA"
NOW="(now() at time zone 'utc')"
case "$1" in
  seed_settle)
    M=$2; T=$3
    $PSQL <<SQL >/dev/null
insert into users (id, username, password_hash, full_name, created_at)
select gen_random_uuid(), 'settle_' || u || '_' || extract(epoch from now())::bigint, 'x', 'Settle user', $NOW
from generate_series(1, 3) u;
create temp table us as select id, row_number() over (order by created_at desc, username) rn from users where username like 'settle_%' order by created_at desc, username limit 3;
insert into auction (id, seller_id, title, "type", status, reserve_price, start_time, commit_end_time, reveal_end_time, end_time, "version", created_at)
select gen_random_uuid(), (select id from us where rn = 1), 'SETTLE-' || g, 'VICKREY', 'COMMIT', 100,
       $NOW - interval '2 hours', $NOW - interval '1 minute', $NOW + interval '$T seconds', $NOW + interval '$T seconds', 0, $NOW
from generate_series(1, $M) g;
insert into vickreybid (id, auction_id, bidder_id, blind_hash, lockup_deposit, actual_bid, is_revealed, created_at, revealed_at)
select gen_random_uuid(), a.id, b.id, repeat('a', 64), 1000, case b.rn when 2 then 500 else 300 end, true, $NOW - interval '90 minutes', $NOW - interval '30 seconds'
from auction a cross join us b
where a.title like 'SETTLE-%' and a.status = 'COMMIT' and b.rn in (2, 3);
SQL
    ;;
  big_bids)
    N=$2
    $PSQL <<SQL | grep -Eo '^[0-9a-f-]{36}$' | head -1
insert into users (id, username, password_hash, full_name, created_at)
select gen_random_uuid(), 'bigbid_' || u || '_' || extract(epoch from now())::bigint, 'x', 'Big bid user', $NOW
from generate_series(1, $N + 1) u;
with seller as (select id from users where username like 'bigbid_1\_%' order by created_at desc limit 1),
     a as (insert into auction (id, seller_id, title, "type", status, reserve_price, start_time, commit_end_time, reveal_end_time, end_time, "version", created_at)
           select gen_random_uuid(), id, 'BIG-BIDS', 'VICKREY', 'COMMIT', 100, $NOW - interval '1 hour', $NOW + interval '2 hours', $NOW + interval '3 hours', $NOW + interval '3 hours', 0, $NOW from seller
           returning id)
insert into vickreybid (id, auction_id, bidder_id, blind_hash, lockup_deposit, is_revealed, created_at)
select gen_random_uuid(), (select id from a), u.id, repeat('b', 64), 1000, false, $NOW
from users u where u.username like 'bigbid_%' and u.username not like 'bigbid_1\_%'
  and u.created_at = (select max(created_at) from users where username like 'bigbid_%')
returning auction_id;
SQL
    ;;
  settle_progress)
    $PSQL -c "select count(*) filter (where status <> 'SETTLED'), count(*) filter (where status = 'SETTLED') from auction where title like 'SETTLE-%'" | tr '|' ' '
    ;;
esac
