#!/bin/sh
# 4.3: logical backup loop (pg_dump custom format). Restore with ops/restore-backup.sh.
set -u
mkdir -p /backups
until pg_isready -q; do sleep 2; done
while true; do
  f="/backups/kronyka-$(date -u +%Y%m%dT%H%M%SZ).dump"
  if pg_dump -Fc -f "$f.tmp" && mv "$f.tmp" "$f"; then
    echo "backup ok: $f ($(du -h "$f" | cut -f1))"
  else
    echo "backup FAILED"; rm -f "$f.tmp"
  fi
  ls -1t /backups/*.dump 2>/dev/null | tail -n +$((BACKUP_KEEP + 1)) | xargs -r rm -f
  sleep "$BACKUP_INTERVAL_SECONDS"
done
