#!/usr/bin/env bash
# 4.1: manual failover runbook (Active/Passive redundancy). Promotes the streaming replica and
# repoints both app instances to it. Prints the time from start to the first successful write.
# usage (repo root, JWT_SECRET exported): ops/failover-to-replica.sh
set -euo pipefail
C="docker compose -p ${PROJECT:-kronyka-p2} -f compose.yaml -f compose.phase2.yaml"
start=$(date +%s.%N)
echo "1. promote replica"
docker exec kronyka-postgres-replica psql -U "${POSTGRES_USER:-kronyka}" -d "${POSTGRES_DB:-kronyka}" -tAc "select pg_promote(true, 30)"
echo "2. repoint apps to the promoted node (read routing off: there is no replica any more)"
KRONYKA_PRIMARY_HOST=postgres-replica KRONYKA_FEATURE_READ_REPLICA=false SERVER_PORT=${SERVER_PORT:-8888} \
  $C up -d --no-deps --wait app app2
echo "3. verify a write through the gateway"
name="fo$(date +%s)"
until curl -sf -o /dev/null -XPOST localhost:${GATEWAY_PORT:-8000}/api/auth/register -H 'Content-Type: application/json' \
      -d "{\"username\":\"$name\",\"password\":\"Passw0rd!\",\"full_name\":\"Failover\"}"; do sleep 0.5; done
echo "write OK after $(echo "$(date +%s.%N) - $start" | bc) s"
echo "Rebuild a new replica from the promoted node afterwards (re-create the old primary as replica)."
