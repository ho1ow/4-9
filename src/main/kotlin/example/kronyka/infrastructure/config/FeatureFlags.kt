package example.kronyka.infrastructure.config

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Configuration

/**
 * Phase 2 feature toggles. Owner: C (task C4/C9).
 *
 * Contract:
 * - Property: `kronyka.feature.<name>.enabled` (kebab-case, see [FeatureFlagKeys]).
 * - Every toggle defaults to `false`, and `false` MUST keep the exact Phase 1 behaviour,
 *   so each improvement can be measured before/after on the same build.
 */
@ConfigurationProperties(prefix = "kronyka.feature")
data class FeatureFlags(
    /** A4: keyset pagination for GET /api/auctions. */
    val keyset: Toggle = Toggle(),
    /** A6: cache-aside in front of AuctionRepository. */
    val cache: Toggle = Toggle(),
    /** A7: transactional outbox + relay. */
    val outbox: Toggle = Toggle(),
    /** A8: settlement claims rows with FOR UPDATE SKIP LOCKED. */
    val settleSkipLocked: Toggle = Toggle(),
    /** B6: bounded concurrency for password hashing. */
    val bulkhead: Toggle = Toggle(),
    /** C5: Redis fast-fail gate for Dutch buy-now. */
    val dutchGate: Toggle = Toggle(),
    /** C5 option 2: Redis Streams queue for Dutch buy-now (takes precedence over the gate). */
    val dutchQueue: Toggle = Toggle(),
    /** C6: circuit breaker around Redis calls. */
    val circuitBreaker: Toggle = Toggle(),
    /** A10 + C10: route read-only transactions (list/detail) to the streaming replica. */
    val readReplica: Toggle = Toggle(),
) {
    data class Toggle(val enabled: Boolean = false)
}

/** Property names for `@ConditionalOnProperty(name = [...], havingValue = "true")`. */
object FeatureFlagKeys {
    const val KEYSET = "kronyka.feature.keyset.enabled"
    const val CACHE = "kronyka.feature.cache.enabled"
    const val OUTBOX = "kronyka.feature.outbox.enabled"
    const val SETTLE_SKIP_LOCKED = "kronyka.feature.settle-skip-locked.enabled"
    const val BULKHEAD = "kronyka.feature.bulkhead.enabled"
    const val DUTCH_GATE = "kronyka.feature.dutch-gate.enabled"
    const val DUTCH_QUEUE = "kronyka.feature.dutch-queue.enabled"
    const val CIRCUIT_BREAKER = "kronyka.feature.circuit-breaker.enabled"
    const val READ_REPLICA = "kronyka.feature.read-replica.enabled"
}

@Configuration
@EnableConfigurationProperties(FeatureFlags::class)
class FeatureFlagsConfig
