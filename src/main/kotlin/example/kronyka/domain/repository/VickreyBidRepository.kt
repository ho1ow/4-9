package example.kronyka.domain.repository

import example.kronyka.domain.model.VickreyBid
import kotlin.uuid.Uuid

interface VickreyBidRepository {
    fun findByAuctionIdAndBidderId(auctionId: Uuid, bidderId: Uuid): VickreyBid?

    /** Same as [findByAuctionIdAndBidderId] with a row lock (FOR UPDATE), so commit and reveal serialize. */
    fun findByAuctionIdAndBidderIdForUpdate(auctionId: Uuid, bidderId: Uuid): VickreyBid? =
        findByAuctionIdAndBidderId(auctionId, bidderId)
    fun upsert(bid: VickreyBid)
    fun findAllRevealedBidsByAuctionId(auctionId: Uuid): List<VickreyBid>
    fun countCommitmentsByAuctionId(auctionId: Uuid): Long

    /**
     * A3 (fixes V28): upsert and return the row as persisted. Under concurrent commits from the
     * same bidder every caller gets the same `id` (the first insert wins the unique key).
     */
    fun upsertReturning(bid: VickreyBid): VickreyBid {
        upsert(bid)
        return findByAuctionIdAndBidderId(bid.auctionId, bid.bidderId) ?: bid
    }
}
