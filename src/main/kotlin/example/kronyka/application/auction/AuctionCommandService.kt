package example.kronyka.application.auction

import example.kronyka.domain.event.AuctionCancelled
import example.kronyka.domain.event.AuctionEvent
import example.kronyka.domain.event.AuctionSold
import example.kronyka.domain.model.Auction
import example.kronyka.domain.model.DutchAuction
import example.kronyka.domain.model.DutchPurchaseConflictException
import example.kronyka.domain.model.VickreyAuction
import example.kronyka.domain.model.VickreyBid
import example.kronyka.domain.port.DutchPurchaseGate
import example.kronyka.domain.repository.OutboxRepository
import example.kronyka.domain.service.AuctionService
import example.kronyka.domain.service.DutchAuctionService
import example.kronyka.domain.service.VickreyAuctionService
import example.kronyka.infrastructure.observability.MetricNames
import io.micrometer.core.instrument.MeterRegistry
import org.springframework.beans.factory.ObjectProvider
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Write use cases (A5). Owns the transaction boundary instead of the controllers and appends
 * outbox events (A7) in the same transaction as the state change.
 *
 * Dependency direction: presentation -> application -> domain <- infrastructure.
 */
@Service
class AuctionCommandService(
    private val auctionService: AuctionService,
    private val vickreyAuctionService: VickreyAuctionService,
    private val dutchAuctionService: DutchAuctionService,
    private val purchaseGate: DutchPurchaseGate,
    private val outbox: ObjectProvider<OutboxRepository>,
    private val meterRegistry: ObjectProvider<MeterRegistry>,
    transactionManager: ObjectProvider<PlatformTransactionManager>,
) {
    private val tx: TransactionTemplate? = transactionManager.ifAvailable?.let(::TransactionTemplate)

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

    /** A1: the domain service takes FOR UPDATE on the auction row (fixes C2). */
    @Transactional
    fun cancelAuction(auctionId: Uuid, sellerId: Uuid): Auction =
        auctionService.cancelAuction(auctionId = auctionId, userId = sellerId)
            .also { append(AuctionCancelled(auctionId, Clock.System.now())) }

    /** A1: FOR SHARE on the auction row; A3: returns the persisted bid (fixes V28). */
    @Transactional
    fun commitBid(auctionId: Uuid, bidderId: Uuid, blindHash: String, lockupDeposit: Long): VickreyBid =
        vickreyAuctionService.commitBid(auctionId, bidderId, blindHash, lockupDeposit)

    @Transactional
    fun revealBid(auctionId: Uuid, bidderId: Uuid, actualBid: Long, secretSalt: String): VickreyBid =
        vickreyAuctionService.revealBid(auctionId, bidderId, actualBid, secretSalt)

    /**
     * A9 + C5. With the gate active: validate (cached read) -> gate -> one conditional UPDATE.
     * Losers are rejected by the gate without a database transaction.
     * With the default open gate this is exactly the Phase 1 path (one transaction).
     */
    fun buyDutch(auctionId: Uuid, buyerId: Uuid, maxPrice: Long? = null): DutchAuction {
        if (purchaseGate.active) {
            dutchAuctionService.checkCanBuy(auctionId, buyerId)
            if (!purchaseGate.tryAcquire(auctionId, buyerId)) {
                meterRegistry.ifAvailable?.counter(MetricNames.DUTCH_GATE_REJECTED)?.increment()
                throw DutchPurchaseConflictException("Dutch auction has already been sold")
            }
        }
        try {
            val sold = inTransaction {
                dutchAuctionService.buyNow(auctionId = auctionId, buyerId = buyerId, maxPrice = maxPrice)
                    .also { append(AuctionSold(it.id, buyerId, it.finalPrice ?: 0, Clock.System.now())) }
            }
            purchaseGate.markSold(auctionId)
            return sold
        } catch (ex: RuntimeException) {
            // Conflict = sold (or modified) in the database: keep the gate closed. Anything else
            // (window closed, max_price, not found) must not block other buyers.
            if (ex !is DutchPurchaseConflictException) purchaseGate.release(auctionId)
            throw ex
        }
    }

    private fun <T : Any> inTransaction(block: () -> T): T =
        tx?.execute { block() } ?: block()

    private fun append(event: AuctionEvent) {
        outbox.ifAvailable?.append(event)
    }
}
