package example.kronyka.application.auction

import example.kronyka.domain.event.AuctionCancelled
import example.kronyka.domain.event.AuctionEvent
import example.kronyka.domain.model.Auction
import example.kronyka.domain.model.ConcurrentFirstCommitmentException
import example.kronyka.domain.model.DutchAuction
import example.kronyka.domain.model.DutchPurchaseConflictException
import example.kronyka.domain.model.VickreyAuction
import example.kronyka.domain.model.VickreyBid
import example.kronyka.domain.port.DutchPurchaseGate
import example.kronyka.domain.port.DutchPurchaseOutcome
import example.kronyka.domain.port.DutchPurchaseProcessor
import example.kronyka.domain.port.DutchPurchaseQueue
import example.kronyka.domain.port.DutchPurchaseRequest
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
    private val processor: DutchPurchaseProcessor,
    private val queue: ObjectProvider<DutchPurchaseQueue>,
    private val outbox: ObjectProvider<OutboxRepository>,
    private val meterRegistry: ObjectProvider<MeterRegistry>,
    transactionManager: ObjectProvider<PlatformTransactionManager>? = null,
) {
    private val tx: TransactionTemplate? = transactionManager?.ifAvailable?.let(::TransactionTemplate)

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

    /**
     * A1: FOR SHARE on the auction row; A3: returns the persisted bid (fixes V28).
     * A first commitment overtaken by another commitment of the same bidder is rolled back and run once
     * more in a new transaction: the row exists then, so it is locked and judged like a re-commitment.
     */
    fun commitBid(auctionId: Uuid, bidderId: Uuid, blindHash: String, lockupDeposit: Long): VickreyBid {
        val attempt = { vickreyAuctionService.commitBid(auctionId, bidderId, blindHash, lockupDeposit) }
        return try {
            inNewTransaction(attempt)
        } catch (ex: ConcurrentFirstCommitmentException) {
            inNewTransaction(attempt)
        }
    }

    private fun <T : Any> inNewTransaction(block: () -> T): T = tx?.execute { block() } ?: block()

    @Transactional
    fun revealBid(auctionId: Uuid, bidderId: Uuid, actualBid: Long, secretSalt: String): VickreyBid =
        vickreyAuctionService.revealBid(auctionId, bidderId, actualBid, secretSalt)

    /**
     * Dutch buy-now. Three interchangeable paths, selected by toggles (measured against each other):
     * - `dutch-queue` (C5 option 2): queued, processed one at a time per instance;
     * - `dutch-gate` (C5): validate (cached read) -> Redis SET NX -> one conditional UPDATE;
     *   losers are rejected without a database transaction;
     * - neither: the Phase 1 path (one transaction per request).
     */
    fun buyDutch(auctionId: Uuid, buyerId: Uuid, maxPrice: Long? = null): DutchPurchaseOutcome.Sold {
        val request = DutchPurchaseRequest(auctionId, buyerId, maxPrice)
        queue.ifAvailable?.let { return it.submit(request).orThrow() }

        if (purchaseGate.active) {
            dutchAuctionService.checkCanBuy(auctionId, buyerId)
            if (!purchaseGate.tryAcquire(auctionId, buyerId)) {
                meterRegistry.ifAvailable?.counter(MetricNames.DUTCH_GATE_REJECTED)?.increment()
                throw DutchPurchaseConflictException("Dutch auction has already been sold")
            }
        }
        val outcome = processor.process(request)
        if (outcome is DutchPurchaseOutcome.Sold) {
            purchaseGate.markSold(auctionId)
        } else if ((outcome as DutchPurchaseOutcome.Failed).kind != DutchPurchaseOutcome.Kind.CONFLICT) {
            // Conflict = sold (or modified) in the database: keep the gate closed. Anything else
            // (window closed, max_price, not found) must not block other buyers.
            purchaseGate.release(auctionId)
        }
        return outcome.orThrow()
    }

    private fun append(event: AuctionEvent) {
        outbox.ifAvailable?.append(event)
    }
}
