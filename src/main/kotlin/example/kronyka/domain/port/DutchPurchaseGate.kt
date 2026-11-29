package example.kronyka.domain.port

import kotlin.uuid.Uuid

/**
 * Fast-fail gate in front of the Dutch buy-now database update. Owner: C (task C5).
 *
 * Only the first caller per auction gets `true`; everyone else is rejected (409) without
 * touching the database. The conditional UPDATE in the repository stays the source of truth:
 * the gate is an optimisation, never the only guard.
 *
 * Vickrey does not need a gate: each bidder writes its own (auction_id, bidder_id) row, so
 * there is no single hot row to race for (commit at 300 req/s: p95 13 ms).
 */
interface DutchPurchaseGate {
    /** @return true if this buyer may proceed to the database. */
    fun tryAcquire(auctionId: Uuid, buyerId: Uuid): Boolean

    /** Re-open the gate when the database purchase did not happen (e.g. auction ended). */
    fun release(auctionId: Uuid)
}

/** Default: always lets the request through, i.e. Phase 1 behaviour. */
class OpenDutchPurchaseGate : DutchPurchaseGate {
    override fun tryAcquire(auctionId: Uuid, buyerId: Uuid): Boolean = true
    override fun release(auctionId: Uuid) = Unit
}
