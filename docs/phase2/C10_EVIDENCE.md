# C10 evidence: read replica

Collected with `bench/scripts/c10_evidence.sh` on a local Docker stack (postgres, postgres-replica, redis,
one app with `KRONYKA_FEATURE_READ_REPLICA=true`), 400 seeded auctions.

| Check | Result |
|---|---|
| Streaming replication | `walreceiver | streaming | async`, replay lag 0 bytes |
| Replica is a hot standby | `pg_is_in_recovery() = t` |
| Marker written on the primary visible on the replica | 205 ms (upper bound: each poll is a `docker exec`) |
| 500 `GET /auctions` | replica +87 transactions; the rest served by the 1 s list cache |
| 100 `GET /price` | 12 on the replica, the rest on the primary (price is routed to the primary by design) |
| Replica stopped, 100 `GET /auctions` | 100 ok, 0 failed (reads fall back to the primary) |
| Replica restarted | streaming again |

Transaction counters include background work (outbox relay, scheduler, health checks), so the
counts show where reads go, not exact request counts.

Raw output:

```
# C10 evidence 2026-12-23T00:11:49Z, commit b8fd4fb
## 1. pg_stat_replication on the primary (application_name|state|sync_state|replay_lag_bytes)
walreceiver|streaming|async|0
## 2. replica is a hot standby (pg_is_in_recovery)
t
## 3. marker propagation (write on primary, poll replica)
marker c10-1797984709887344018 visible on replica after 205 ms
## 4. read routing: transactions on each node during 500 GET /auctions
primary +100 xact, replica +87 xact
## 5. Dutch price stays on the primary (100 GET /price)
primary +318 xact, replica +12 xact (app-side cache may absorb some reads)
## 6. replica down: reads must keep working (falls back to primary)
with replica stopped: 100 ok, 0 failed
walreceiver|streaming
```
