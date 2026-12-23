package example.kronyka.infrastructure.redis

import com.github.benmanes.caffeine.cache.Caffeine
import example.kronyka.domain.port.DutchPurchaseGate
import example.kronyka.domain.port.OpenDutchPurchaseGate
import example.kronyka.infrastructure.config.FeatureFlagKeys
import example.kronyka.infrastructure.resilience.ResilientCall
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.data.redis.core.StringRedisTemplate
import java.time.Duration
import kotlin.uuid.Uuid

/**
 * C5: Redis gate for Dutch buy-now.
 * - `SET kronyka:dutch:{id}:sold <buyer> NX EX 3600`: only the first buyer proceeds to the DB.
 * - A per-instance "sold" set answers repeat clicks without a Redis round-trip.
 * - Redis failure -> fallback `true`: the conditional UPDATE in the database still decides.
 */
class RedisDutchPurchaseGate(
    private val redis: StringRedisTemplate,
    private val resilientCall: ResilientCall,
) : DutchPurchaseGate {
    private val locallySold = Caffeine.newBuilder()
        .maximumSize(100_000)
        .expireAfterWrite(Duration.ofHours(1))
        .build<Uuid, Boolean>()

    override fun tryAcquire(auctionId: Uuid, buyerId: Uuid): Boolean {
        if (locallySold.getIfPresent(auctionId) == true) return false
        val acquired = resilientCall.call("redis-dutch-gate", fallback = { true }) {
            redis.opsForValue().setIfAbsent(RedisKeys.dutchSold(auctionId), buyerId.toString(), TTL) == true
        }
        // A held gate can belong to a purchase that has not completed yet.
        // Only mark the auction sold after the database confirms the purchase.
        return acquired
    }

    override fun release(auctionId: Uuid) {
        locallySold.invalidate(auctionId)
        resilientCall.call("redis-dutch-gate", fallback = { Unit }) {
            redis.delete(RedisKeys.dutchSold(auctionId))
            Unit
        }
    }

    override fun markSold(auctionId: Uuid) = locallySold.put(auctionId, true)

    /**
     * Open the Redis connection at startup. Measured: with a lazy connection, the first burst of a
     * flash sale (500 buyers) timed out on the connect, opened the circuit and sent 495/500 buyers
     * to the database, i.e. the gate did nothing exactly when it was needed.
     */
    fun warmUp() {
        resilientCall.call("redis-dutch-gate-warmup", fallback = { Unit }) {
            redis.execute { connection -> connection.ping() }
            Unit
        }
    }

    private companion object {
        val TTL: Duration = Duration.ofHours(1)
    }
}

@Configuration
class DutchGateConfig {
    @Bean
    @ConditionalOnProperty(name = [FeatureFlagKeys.DUTCH_GATE], havingValue = "true")
    fun redisDutchPurchaseGate(redis: StringRedisTemplate, resilientCall: ResilientCall): DutchPurchaseGate =
        RedisDutchPurchaseGate(redis, resilientCall).also { it.warmUp() }

    @Bean
    @ConditionalOnMissingBean(DutchPurchaseGate::class)
    fun openDutchPurchaseGate(): DutchPurchaseGate = OpenDutchPurchaseGate()
}
