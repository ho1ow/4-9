package example.kronyka.domain.repository

import example.kronyka.domain.model.Auction
import example.kronyka.domain.model.AuctionCursor
import example.kronyka.domain.model.AuctionPage
import example.kronyka.domain.model.AuctionStatus
import example.kronyka.domain.model.AuctionType
import example.kronyka.domain.model.DutchAuction
import example.kronyka.domain.model.VickreyAuction
import kotlin.time.Instant
import kotlin.uuid.Uuid

interface AuctionRepository {
    fun findById(id: Uuid): Auction?
    fun findAll(type: AuctionType?, status: AuctionStatus?, offset: Long, limit: Int): AuctionPage
    fun save(auction: Auction)
    fun findExpiredUnsettledVickreyAuctions(beforeTime: Instant, limit: Int = 50): List<VickreyAuction>
    fun tryCompleteDutchPurchase(
        auctionId: Uuid,
        buyerId: Uuid,
        expectedVersion: Long,
        finalPrice: Long,
        now: Instant
    ): Boolean
    fun tryCancelDutchAuction(
        auctionId: Uuid,
        sellerId: Uuid,
        expectedVersion: Long
    ): Boolean

    // ---------------------------------------------------------------- Phase 2

    // A1: exclusive row lock (cancel)
    fun findByIdForUpdate(id: Uuid): Auction? = findById(id)

    // A1: shared row lock (commit)
    fun findByIdForShare(id: Uuid): Auction? = findById(id)

    // A4: lấy trang tiếp theo bằng cursor
    fun findPageAfter(type: AuctionType?, status: AuctionStatus?, after: AuctionCursor?, limit: Int): List<Auction> =
        findAll(type, status, 0, Int.MAX_VALUE).items
            .filter { after == null || it.createdAt < after.createdAt || (it.createdAt == after.createdAt && it.id.toString() < after.id.toString()) }
            .take(limit)

    // A8: claim phiên đấu Vickrey đã hết hạn để thanh toán, giới hạn số lượng
    fun claimExpiredVickreyForSettlement(beforeTime: Instant, limit: Int): List<VickreyAuction> =
        findExpiredUnsettledVickreyAuctions(beforeTime, limit)

    // A8: đánh dấu phiên đấu Vickrey đã thanh toán
    fun markSettled(auctionId: Uuid, winnerId: Uuid?, finalPrice: Long?, secondBidderId: Uuid?): Boolean {
        val auction = findById(auctionId) as? VickreyAuction ?: return false
        if (auction.status == AuctionStatus.SETTLED ||
            auction.status == AuctionStatus.CANCELLED
        ) return false
        save(auction.copy(status = AuctionStatus.SETTLED, winnerId = winnerId, finalPrice = finalPrice, secondBidderId = secondBidderId))
        return true
    }

    // A9: vừa cập nhật mua hàng vừa trả về luôn DutchAuction
    fun completeDutchPurchase(
        auctionId: Uuid,
        buyerId: Uuid,
        expectedVersion: Long,
        finalPrice: Long,
        now: Instant,
    ): DutchAuction? =
        if (tryCompleteDutchPurchase(auctionId, buyerId, expectedVersion, finalPrice, now)) findById(auctionId) as? DutchAuction
        else null
}
