#!/usr/bin/env bash
# 4.3: restore the newest (or a given) backup into a scratch database and verify it.
# usage: ops/restore-backup.sh [dump-file-name] [target-db=kronyka_restore]
# Restoring over the live database is a deliberate manual step: drop/rename it yourself first.
set -euo pipefail
FILE=${1:-$(docker exec kronyka-pg-backup sh -c 'ls -1t /backups/*.dump | head -1')}
TARGET=${2:-kronyka_restore}
echo "restoring $FILE into $TARGET"
start=$(date +%s)
docker exec kronyka-pg-backup sh -c "dropdb --if-exists $TARGET && createdb $TARGET && pg_restore --no-owner -d $TARGET $FILE"
docker exec kronyka-pg-backup psql -d "$TARGET" -tAc \
  "select 'users='||(select count(*) from users)||' auctions='||(select count(*) from auction)||' bids='||(select count(*) from vickreybid)"
echo "restore took $(( $(date +%s) - start )) s"
