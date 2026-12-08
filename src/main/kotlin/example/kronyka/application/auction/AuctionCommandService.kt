package example.kronyka.application.auction

import example.kronyka.domain.event.AuctionCancelled
import example.kronyka.domain.event.AuctionSold
import example.kronyka.domain.event.AuctionEvent
import example.kronyka.domain.model.Auction
import example.kronyka.domain.model.DutchAuction
import example.kronyka.domain.model.VickreyAuction
import example.kronyka.domain.model.VickreyBid
import example.kronyka.domain.repository.OutboxRepository
import example.kronyka.domain.service.AuctionService
import example.kronyka.domain.service.DutchAuctionService
import example.kronyka.domain.service.VickreyAuctionService
import org.springframework.beans.factory.ObjectProvider
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import kotlin.time.Clock
import kotlin.time.Instant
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
 *
 * Dependency direction: presentation -> application -> domain <- infrastructure.
 * Not used yet: behaviour is unchanged until step 1 is done.
 */
@Service
class AuctionCommandService(
    private val auctionService: AuctionService,
    private val vickreyAuctionService: VickreyAuctionService,
    private val dutchAuctionService: DutchAuctionService,
    private val outbox: ObjectProvider<OutboxRepository>,
) {
    @Transactional
    fun createVickreyAuction(
        sellerId: Uuid, title: String, startTime: Instant, reservePrice: Long,
        commitEndTime: Instant, revealEndTime: Instant,
    ): VickreyAuction = vickreyAuctionService.createVickreyAuction(
        sellerId = sellerId, title = title, startTime = startTime, reservePrice = reservePrice,
        commitEndTime = commitEndTime, revealEndTime = revealEndTime,
    )

    @Transactional
    fun createDutchAuction(
        sellerId: Uuid, title: String, startPrice: Long, floorPrice: Long, stepDecrement: Long,
        stepIntervalSeconds: Long, startTime: Instant, endTime: Instant,
    ): DutchAuction = dutchAuctionService.createDutchAuction(
        sellerId = sellerId, title = title, startPrice = startPrice, floorPrice = floorPrice,
        stepDecrement = stepDecrement, stepIntervalSeconds = stepIntervalSeconds,
        startTime = startTime, endTime = endTime,
    )

    @Transactional
    fun cancelAuction(auctionId: Uuid, sellerId: Uuid): Auction =
        auctionService.cancelAuction(auctionId = auctionId, userId = sellerId)
        .also { append(AuctionCancelled(auctionId, Clock.System.now())) }

    @Transactional
    fun commitBid(auctionId: Uuid, bidderId: Uuid, blindHash: String, lockupDeposit: Long): VickreyBid =
        vickreyAuctionService.commitBid(auctionId, bidderId, blindHash, lockupDeposit)

    @Transactional
    fun revealBid(auctionId: Uuid, bidderId: Uuid, actualBid: Long, secretSalt: String): VickreyBid =
        vickreyAuctionService.revealBid(auctionId, bidderId, actualBid, secretSalt)

    @Transactional
    fun buyDutch(
        auctionId: Uuid,
        buyerId: Uuid,
        maxPrice: Long? = null,
    ): DutchAuction {
        val sold = dutchAuctionService.buyNow(
            auctionId = auctionId,
            buyerId = buyerId,
            maxPrice = maxPrice,
        )

        append(
            AuctionSold(
                auctionId = sold.id,
                buyerId = buyerId,
                finalPrice = checkNotNull(sold.finalPrice),
                occurredAt = Clock.System.now(),
            )
        )

        return sold
    }

    private fun append(event: AuctionEvent) {
        outbox.ifAvailable?.append(event)
    }
}
