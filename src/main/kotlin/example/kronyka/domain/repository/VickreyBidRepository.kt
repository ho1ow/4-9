package example.kronyka.domain.repository

import example.kronyka.domain.model.VickreyBid
import kotlin.uuid.Uuid

interface VickreyBidRepository {
    fun findByAuctionIdAndBidderId(auctionId: Uuid, bidderId: Uuid): VickreyBid?
    fun upsert(bid: VickreyBid)
    fun findAllRevealedBidsByAuctionId(auctionId: Uuid): List<VickreyBid>
    fun countCommitmentsByAuctionId(auctionId: Uuid): Long

    // A3: upsert rồi trả về bid mới được upsert, nếu không tìm thấy thì trả về bid cũ
    fun upsertReturning(bid: VickreyBid): VickreyBid {
        upsert(bid)
        return findByAuctionIdAndBidderId(bid.auctionId, bid.bidderId) ?: bid
    }

}