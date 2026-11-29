package example.kronyka.domain.model

import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Current Dutch price and how long it stays valid (HTTP caching, SSE). */
data class DutchPriceQuote(
    val auctionId: Uuid,
    val price: Long,
    val nextChangeAt: Instant?,
    val status: AuctionStatus,
    val endTime: Instant,
)
