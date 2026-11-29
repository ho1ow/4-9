package example.kronyka.infrastructure.persistence

import example.kronyka.domain.event.AuctionEvent
import example.kronyka.domain.event.OutboxMessage
import example.kronyka.domain.repository.OutboxRepository
import example.kronyka.infrastructure.config.FeatureFlagKeys
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Repository
import kotlin.uuid.Uuid

/**
 * Exposed implementation of [OutboxRepository]. Owner: A (task A7).
 * Only created when `kronyka.feature.outbox.enabled=true`; fails loudly until implemented.
 */
@Repository
@ConditionalOnProperty(name = [FeatureFlagKeys.OUTBOX], havingValue = "true")
class ExposedOutboxRepository : OutboxRepository {
    override fun append(event: AuctionEvent) {
        TODO("A7: insert into OutboxTable (serialize event to JSON payload)")
    }

    override fun fetchPending(limit: Int): List<OutboxMessage> {
        TODO("A7: select unpublished rows ORDER BY created_at LIMIT ? FOR UPDATE SKIP LOCKED")
    }

    override fun markPublished(ids: List<Uuid>) {
        TODO("A7: update published_at = now() where id in (...)")
    }
}
