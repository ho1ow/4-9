#!/bin/sh
# Read replica bootstrap (C10): clone the primary once with pg_basebackup, then run as hot standby.
set -e
if [ ! -s "$PGDATA/PG_VERSION" ]; then
  mkdir -p "$PGDATA" && chown -R postgres:postgres "$(dirname "$PGDATA")" && chmod 700 "$PGDATA"
  until gosu postgres pg_isready -h "$PRIMARY_HOST" -p 5432 -q; do echo "waiting for primary"; sleep 1; done
  gosu postgres env PGPASSWORD="$REPLICATION_PASSWORD" \
    pg_basebackup -h "$PRIMARY_HOST" -p 5432 -U replicator -D "$PGDATA" -R -X stream -C -S replica1 -P
fi
exec gosu postgres postgres \
  -c hot_standby=on \
  -c shared_preload_libraries=pg_stat_statements \
  -c pg_stat_statements.track=top \
  -c shared_buffers=256MB \
  -c effective_cache_size=768MB \
  -c random_page_cost=1.1
