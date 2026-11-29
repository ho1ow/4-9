package example.kronyka.infrastructure.observability

/**
 * Metric names shared by the team (prefix `kronyka_`). Owner: C (task C7).
 * Register with Micrometer, e.g. `meterRegistry.counter(MetricNames.CACHE_HIT).increment()`.
 * Prometheus scrapes them from `/actuator/prometheus` (internal network only).
 */
object MetricNames {
    const val CACHE_HIT = "kronyka_cache_hit"                    // A6
    const val CACHE_MISS = "kronyka_cache_miss"                  // A6
    const val OUTBOX_PENDING = "kronyka_outbox_pending"          // A7 (gauge)
    const val SETTLE_TOTAL = "kronyka_settle"                    // A8
    const val BCRYPT_REJECTED = "kronyka_bcrypt_rejected"        // B6
    const val DUTCH_GATE_REJECTED = "kronyka_dutch_gate_rejected" // C5
    const val REDIS_FALLBACK = "kronyka_redis_fallback"          // C6
    const val CIRCUIT_STATE = "kronyka_circuit_state"            // C6 (gauge)
    const val SSE_CONNECTIONS = "kronyka_sse_connections"        // A8 (gauge)
    const val REPLICA_UP = "kronyka_replica_up"                  // A10 (gauge)
}
