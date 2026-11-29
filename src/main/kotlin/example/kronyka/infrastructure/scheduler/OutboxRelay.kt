package example.kronyka.infrastructure.scheduler

import example.kronyka.domain.repository.OutboxRepository
import example.kronyka.infrastructure.cache.AuctionCache
import example.kronyka.infrastructure.config.FeatureFlagKeys
import example.kronyka.infrastructure.redis.RedisKeys
import example.kronyka.infrastructure.resilience.ResilientCall
import org.slf4j.LoggerFactory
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
    transactionManager: PlatformTransactionManager,
) {
    private val logger = LoggerFactory.getLogger(OutboxRelay::class.java)
    private val tx = TransactionTemplate(transactionManager)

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
            }
            outboxRepository.markPublished(pending.map { it.id })
            pending.size
        } ?: 0
        if (published > 0) logger.debug("Relayed {} outbox message(s)", published)
    }
}
