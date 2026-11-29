# Phase 2 code structure and ownership

Three owners, split by quality attribute: **A** data & correctness, **B** security & gateway,
**C** measurement, Redis & availability. Task IDs (A1..C9) match the team plan.

## Rules

1. **Toggle off = Phase 1.** Every improvement is behind `kronyka.feature.<name>.enabled`
   (default `false`, env `KRONYKA_FEATURE_<NAME>`), so the same build is measured before/after.
2. **Scaffolds are safe.** Every new class is a pass-through, a no-op, or only created when its
   toggle is on; unfinished parts fail loudly with `TODO("<task id>: ...")`.
3. **Layers.** `presentation -> application -> domain <- infrastructure`. `domain/` stays free of
   framework imports (ports, events, models only).
4. **Redis is optional.** All Redis calls go through `ResilientCall`; the database stays the source of truth.
5. **No regression.** `bench/functional/suite.py` keeps its 70 baseline PASS cases on every PR.

## Where code goes

```
src/main/kotlin/example/kronyka/
├── application/auction/AuctionCommandService.kt   A  use cases own @Transactional (A5); row locks (A1)
├── domain/
│   ├── event/AuctionEvent.kt                      A  outbox events (A7)
│   ├── port/DutchPurchaseGate.kt                  C  gate contract + open default (C5); A calls it (A9)
│   └── repository/OutboxRepository.kt             A  outbox port (A7)
├── infrastructure/
│   ├── cache/                                     A  AuctionCache, CachingAuctionRepository, CacheConfig (A6)
│   ├── config/FeatureFlags.kt                     C  toggles + property keys
│   ├── observability/MetricNames.kt               C  shared metric names (C7)
│   ├── persistence/
│   │   ├── ExposedOutboxRepository.kt             A  (A7)
│   │   ├── tables/OutboxTable.kt                  A  (A7)
│   │   ├── routing/ReadReplicaRouting.kt          A  read-only tx -> replica (A10)
│   │   └── Exposed*Repository.kt (existing)       A  C2/C4/V28 fixes, indexes, keyset, SKIP LOCKED (A1-A4, A8)
│   ├── redis/                                     C  RedisKeys, RedisDutchPurchaseGate (C5)
│   ├── resilience/ResilientCall.kt                C  fallback wrapper -> Resilience4j circuit breaker (C6)
│   ├── scheduler/OutboxRelay.kt                   A  (A7)
│   └── security/BoundedPasswordEncoder.kt         B  BCrypt bulkhead -> 503 (B6)
└── presentation/                                  B  validation (B4), error mapping, response trimming (B8)

gateway/            B  nginx.conf (rate limit, body/header limits, LB), modsecurity/ (B7, B9)
monitoring/         C  prometheus.yml, grafana provisioning + dashboard (C7)
bench/              C  functional suite, seed, k6 scenarios, Kaggle runner (C1-C3, C9)
compose.phase2.yaml C  redis, gateway, prometheus, grafana, exporters, postgres-replica overlay (C4, C7, C10)
```

## Toggles

| Property | Env | Owner | Task |
|---|---|---|---|
| `kronyka.feature.keyset.enabled` | `KRONYKA_FEATURE_KEYSET` | A | A4 |
| `kronyka.feature.cache.enabled` | `KRONYKA_FEATURE_CACHE` | A | A6 |
| `kronyka.feature.outbox.enabled` | `KRONYKA_FEATURE_OUTBOX` | A | A7 |
| `kronyka.feature.settle-skip-locked.enabled` | `KRONYKA_FEATURE_SETTLE_SKIP_LOCKED` | A | A8 |
| `kronyka.feature.bulkhead.enabled` | `KRONYKA_FEATURE_BULKHEAD` | B | B6 |
| `kronyka.feature.dutch-gate.enabled` | `KRONYKA_FEATURE_DUTCH_GATE` | C | C5 |
| `kronyka.feature.circuit-breaker.enabled` | `KRONYKA_FEATURE_CIRCUIT_BREAKER` | C | C6 |
| `kronyka.feature.read-replica.enabled` | `KRONYKA_FEATURE_READ_REPLICA` | A + C | A10, C10 |

## Cross-owner contracts

| Contract | Producer | Consumer |
|---|---|---|
| Domain exceptions -> HTTP codes in `GlobalExceptionHandler` (e.g. `ErrorCode.SERVICE_OVERLOADED` -> 503) | A, B | B |
| `ResilientCall` bean, Redis connection, `RedisKeys` | C | A (cache), C (gate) |
| `MetricNames` | C | A, B, C |
| Outbox events (`AuctionEvent`) | A | A (cache eviction), optional SSE (A8) |

## Dependencies still to add (by owner, in `build.gradle.kts`)

- C: `spring-boot-starter-data-redis`, `micrometer-registry-prometheus`, `resilience4j-circuitbreaker`.
- A: `com.github.ben-manes.caffeine:caffeine`.

Adding the Redis starter makes `/actuator/health` depend on Redis: C must either run Redis in every
environment or set `management.health.redis.enabled=false` so a Redis outage does not fail health checks.
