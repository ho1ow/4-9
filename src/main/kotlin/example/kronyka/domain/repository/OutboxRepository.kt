package example.kronyka.domain.repository

import example.kronyka.domain.event.AuctionEvent
import example.kronyka.domain.event.OutboxMessage
import kotlin.uuid.Uuid

/**
 * Port for the transactional outbox. Owner: A (task A7).
 * [append] MUST run inside the same database transaction as the state change it describes.
 */
interface OutboxRepository {
    fun append(event: AuctionEvent)
    fun fetchPending(limit: Int): List<OutboxMessage>
    fun markPublished(ids: List<Uuid>)
}
