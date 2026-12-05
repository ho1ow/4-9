#!/usr/bin/env bash
# Record lightweight gateway GET probes during an availability scenario.
# usage: scripts/probe_recovery.sh <url> <duration-seconds> <csv-output>
set -euo pipefail
url=$1
duration=$2
output=$3
mkdir -p "$(dirname "$output")"
printf 'timestamp_utc,status,duration_seconds\n' > "$output"
deadline=$((SECONDS + duration))
while (( SECONDS < deadline )); do
  timestamp=$(date -u +%Y-%m-%dT%H:%M:%S.%3NZ)
  response=$(curl --silent --show-error --output /dev/null --max-time 5 \
    --write-out '%{http_code},%{time_total}' "$url" 2>/dev/null || printf '000,')
  printf '%s,%s\n' "$timestamp" "$response" >> "$output"
  sleep 0.25
done
