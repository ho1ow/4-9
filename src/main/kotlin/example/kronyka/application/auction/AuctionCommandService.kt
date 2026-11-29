package example.kronyka.application.auction

import example.kronyka.domain.model.Auction
import example.kronyka.domain.model.DutchAuction
import example.kronyka.domain.model.VickreyBid
import example.kronyka.domain.service.AuctionService
import example.kronyka.domain.service.DutchAuctionService
import example.kronyka.domain.service.VickreyAuctionService
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import kotlin.uuid.Uuid

/**
 * Application (use-case) layer. Owner: A (task A5).
 *
 * Purpose: own the transaction boundary for write use cases instead of the controllers
 * (today `AuctionController` methods are annotated with `@Transactional`).
 *
 * Migration steps:
 * 1. Point `AuctionController` write endpoints at this service.
 * 2. Remove `@Transactional` from the controller.
 * 3. Append outbox events (A7) here or in the repository, inside the same transaction.
 * 4. Call DutchPurchaseGate in [buyDutch] (A9); the gate itself is implemented by C (C5).
 *
 * Dependency direction: presentation -> application -> domain <- infrastructure.
 * Not used yet: behaviour is unchanged until step 1 is done.
 */
@Service
class AuctionCommandService(
    private val auctionService: AuctionService,
    private val vickreyAuctionService: VickreyAuctionService,
    private val dutchAuctionService: DutchAuctionService,
) {
    @Transactional
    fun cancelAuction(auctionId: Uuid, sellerId: Uuid): Auction =
        // TODO(A1): SELECT ... FOR UPDATE on the auction row so cancel waits for in-flight commits (fixes C2).
        auctionService.cancelAuction(auctionId = auctionId, userId = sellerId)

    @Transactional
    fun commitBid(auctionId: Uuid, bidderId: Uuid, blindHash: String, lockupDeposit: Long): VickreyBid =
        // TODO(A1): SELECT ... FOR SHARE on the auction row: blocks a concurrent cancel but lets
        // commits from different bidders run in parallel (no hot-row serialization).
        // TODO(A3): return the persisted row via ON CONFLICT ... RETURNING (fixes V28).
        vickreyAuctionService.commitBid(auctionId, bidderId, blindHash, lockupDeposit)

    @Transactional
    fun revealBid(auctionId: Uuid, bidderId: Uuid, actualBid: Long, secretSalt: String): VickreyBid =
        vickreyAuctionService.revealBid(auctionId, bidderId, actualBid, secretSalt)

    @Transactional
    fun buyDutch(auctionId: Uuid, buyerId: Uuid): DutchAuction =
        // TODO(A9): call DutchPurchaseGate (implementation + bean by C, task C5) before touching the
        // database, and replace the SELECT/UPDATE/SELECT with a single UPDATE ... RETURNING.
        dutchAuctionService.buyNow(auctionId = auctionId, buyerId = buyerId)
}
