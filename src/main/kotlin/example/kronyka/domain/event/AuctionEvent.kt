package example.kronyka.domain.event

import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Domain events written to the transactional outbox. Owner: A (task A7).
 * Pure Kotlin: no framework imports (domain layer rule).
 */
sealed interface AuctionEvent {
    val auctionId: Uuid
    val occurredAt: Instant
}

data class AuctionSold(
    override val auctionId: Uuid,
    val buyerId: Uuid,
    val finalPrice: Long,
    override val occurredAt: Instant,
) : AuctionEvent

data class AuctionCancelled(
    override val auctionId: Uuid,
    override val occurredAt: Instant,
) : AuctionEvent

data class AuctionSettled(
    override val auctionId: Uuid,
    val winnerId: Uuid?,
    val finalPrice: Long?,
    override val occurredAt: Instant,
) : AuctionEvent

/** A stored outbox row waiting to be published by the relay. */
data class OutboxMessage(
    val id: Uuid,
    val event: AuctionEvent,
    val createdAt: Instant,
)
