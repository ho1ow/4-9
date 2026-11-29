#!/usr/bin/env bash
# Prints DB work counters on the primary: committed transactions and total statements executed.
# Run before and after a scenario; the difference is the database load caused by it.
docker exec kronyka-postgres psql -U kronyka -d kronyka -tA -F' ' -c \
  "select (select xact_commit from pg_stat_database where datname='kronyka'),
          (select coalesce(sum(calls),0) from pg_stat_statements s join pg_database d on d.oid=s.dbid where d.datname='kronyka')"
