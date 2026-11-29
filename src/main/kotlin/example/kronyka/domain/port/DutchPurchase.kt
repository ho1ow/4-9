package example.kronyka.domain.port

import example.kronyka.domain.model.AuctionException
import example.kronyka.domain.model.AuctionNotFoundException
import example.kronyka.domain.model.DutchPriceChangedException
import example.kronyka.domain.model.DutchPurchaseConflictException
import example.kronyka.domain.model.InvalidAuctionStateException
import kotlin.uuid.Uuid

/** A buy-now request, as it travels through the queue (C5 option 2). */
data class DutchPurchaseRequest(val auctionId: Uuid, val buyerId: Uuid, val maxPrice: Long?)

/** Result of a purchase attempt; serializable so it can cross instances. */
sealed interface DutchPurchaseOutcome {
    data class Sold(val auctionId: Uuid, val winnerId: Uuid, val finalPrice: Long) : DutchPurchaseOutcome
    data class Failed(val kind: Kind, val message: String) : DutchPurchaseOutcome

    enum class Kind { CONFLICT, PRICE_CHANGED, INVALID_STATE, NOT_FOUND, ERROR }

    /** Turns a failure back into the domain exception the HTTP layer already maps. */
    fun orThrow(): Sold = when (this) {
        is Sold -> this
        is Failed -> throw when (kind) {
            Kind.CONFLICT -> DutchPurchaseConflictException(message)
            Kind.PRICE_CHANGED -> DutchPriceChangedException(message)
            Kind.INVALID_STATE -> InvalidAuctionStateException(message)
            Kind.NOT_FOUND -> AuctionNotFoundException()
            Kind.ERROR -> IllegalStateException(message)
        }
    }

    companion object {
        fun of(ex: Exception): Failed = when (ex) {
            is DutchPurchaseConflictException -> Failed(Kind.CONFLICT, ex.message ?: "Dutch auction has already been sold")
            is DutchPriceChangedException -> Failed(Kind.PRICE_CHANGED, ex.message ?: "Price changed")
            is AuctionNotFoundException -> Failed(Kind.NOT_FOUND, "Auction not found")
            is AuctionException -> Failed(Kind.INVALID_STATE, ex.message ?: "Invalid auction state")
            else -> Failed(Kind.ERROR, "Purchase failed")
        }
    }
}

/** Executes one purchase against the database (one transaction). Implemented in the application layer. */
fun interface DutchPurchaseProcessor {
    fun process(request: DutchPurchaseRequest): DutchPurchaseOutcome
}

/**
 * C5 option 2: Queue-based load leveling. Requests are queued and processed one at a time per
 * instance, so the database sees at most one purchase per instance at any moment, whatever the
 * size of the burst. The caller still gets a synchronous 200/409 (request-reply over the queue).
 */
interface DutchPurchaseQueue {
    fun submit(request: DutchPurchaseRequest): DutchPurchaseOutcome
}
