package example.kronyka.infrastructure.scheduler

import example.kronyka.domain.repository.OutboxRepository
import example.kronyka.infrastructure.config.FeatureFlagKeys
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * Publishes outbox events (cache eviction, Redis pub/sub for SSE). Owner: A (task A7).
 * Only active when `kronyka.feature.outbox.enabled=true`.
 * Safe with several app instances because [OutboxRepository.fetchPending] uses SKIP LOCKED.
 */
@Component
@ConditionalOnProperty(name = [FeatureFlagKeys.OUTBOX], havingValue = "true")
class OutboxRelay(
    private val outboxRepository: OutboxRepository,
) {
    private val logger = LoggerFactory.getLogger(OutboxRelay::class.java)

    @Scheduled(fixedDelayString = "\${kronyka.outbox.relay-delay-ms:500}")
    fun relay() {
        val pending = outboxRepository.fetchPending(limit = 100)
        if (pending.isEmpty()) return
        // TODO(A7): evict AuctionCache entries / publish to Redis, then mark as published.
        logger.debug("Relaying {} outbox message(s)", pending.size)
        outboxRepository.markPublished(pending.map { it.id })
    }
}
