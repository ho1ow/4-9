package example.kronyka.infrastructure.scheduler

import example.kronyka.domain.event.AuctionCancelled
import example.kronyka.domain.event.AuctionSold
import example.kronyka.domain.repository.OutboxRepository
import example.kronyka.infrastructure.cache.GatewayPriceCacheRefresher
import example.kronyka.infrastructure.cache.AuctionCache
import example.kronyka.infrastructure.config.FeatureFlagKeys
import example.kronyka.infrastructure.redis.RedisKeys
import example.kronyka.infrastructure.resilience.ResilientCall
import example.kronyka.infrastructure.observability.MetricNames
import io.micrometer.core.instrument.Gauge
import io.micrometer.core.instrument.MeterRegistry
import org.slf4j.LoggerFactory
import java.util.concurrent.atomic.AtomicLong
import java.util.function.Supplier
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate

/**
 * A7: publishes outbox events. For each event: evict the local cache, publish
 * `<type>:<auctionId>` on Redis channel `kronyka:events` (other instances evict theirs, and SSE
 * can subscribe), then mark the row published. Safe on several instances (SKIP LOCKED).
 * If Redis is down the event is still marked published: remote caches expire by TTL.
 */
@Component
@ConditionalOnProperty(name = [FeatureFlagKeys.OUTBOX], havingValue = "true")
class OutboxRelay(
    private val outboxRepository: OutboxRepository,
    private val auctionCache: ObjectProvider<AuctionCache>,
    private val redis: ObjectProvider<StringRedisTemplate>,
    private val resilientCall: ResilientCall,
    private val priceCacheRefresher: GatewayPriceCacheRefresher,
    transactionManager: PlatformTransactionManager,
    meterRegistry: ObjectProvider<MeterRegistry>,
) {
    private val logger = LoggerFactory.getLogger(OutboxRelay::class.java)
    private val tx = TransactionTemplate(transactionManager)
    private val pending = AtomicLong(0)

    init {
        meterRegistry.ifAvailable?.let {
            Gauge.builder(MetricNames.OUTBOX_PENDING, Supplier<Number> { pending.get() }).register(it)
        }
    }

    /** Monitoring: refreshes `kronyka_outbox_pending` (alert KronykaOutboxBacklog). */
    @Scheduled(fixedDelayString = "\${kronyka.outbox.metrics-delay-ms:10000}", initialDelayString = "\${kronyka.outbox.initial-delay-ms:5000}")
    fun refreshPendingGauge() {
        runCatching { tx.execute { outboxRepository.countPending() } }.getOrNull()?.let(pending::set)
    }

    /** Retention: published events are only needed for debugging; keep one hour. */
    @Scheduled(fixedDelayString = "\${kronyka.outbox.cleanup-delay-ms:60000}", initialDelayString = "\${kronyka.outbox.initial-delay-ms:5000}")
    fun cleanup() {
        val removed = tx.execute { outboxRepository.deletePublishedBefore(Clock.System.now() - 1.hours) } ?: 0
        if (removed > 0) logger.info("Deleted {} published outbox event(s)", removed)
    }

    @Scheduled(fixedDelayString = "\${kronyka.outbox.relay-delay-ms:200}", initialDelayString = "\${kronyka.outbox.initial-delay-ms:5000}")
    fun relay() {
        val published = tx.execute {
            val pending = outboxRepository.fetchPending(limit = 100)
            pending.forEach { message ->
                val auctionId = message.event.auctionId
                auctionCache.ifAvailable?.let { it.evict(auctionId); it.evictLists() }
                val body = "${message.event::class.simpleName}:$auctionId"
                resilientCall.call("redis-publish", fallback = { Unit }) {
                    redis.ifAvailable?.convertAndSend(RedisKeys.EVENTS_CHANNEL, body)
                    Unit
                }
                // Gateway cache: refresh the Dutch price entry so pollers see SOLD/CANCELLED now,
                // not when the cached entry expires (<= 10 s).
                if (message.event is AuctionSold || message.event is AuctionCancelled) {
                    priceCacheRefresher.refresh(auctionId)
                }
            }
            outboxRepository.markPublished(pending.map { it.id })
            pending.size
        } ?: 0
        if (published > 0) logger.debug("Relayed {} outbox message(s)", published)
    }
}
