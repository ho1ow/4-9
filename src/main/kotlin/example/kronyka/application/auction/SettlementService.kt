package example.kronyka.application.auction

import example.kronyka.domain.event.AuctionSettled
import example.kronyka.domain.model.AuctionException
import example.kronyka.domain.repository.AuctionRepository
import example.kronyka.domain.repository.OutboxRepository
import example.kronyka.domain.service.VickreyAuctionService
import example.kronyka.infrastructure.observability.MetricNames
import io.micrometer.core.instrument.MeterRegistry
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * A8: settlement that is safe with several app instances.
 * Layer 1 (always): conditional `UPDATE ... WHERE status NOT IN (SETTLED, CANCELLED)`.
 * Layer 2 (toggle `settle-skip-locked`): claim due rows with `FOR UPDATE SKIP LOCKED` so
 * instances share the work instead of racing for it. The outbox event is written in the same
 * transaction, so each auction emits exactly one `AuctionSettled`.
 */
@Service
class SettlementService(
    private val auctionRepository: AuctionRepository,
    private val vickreyAuctionService: VickreyAuctionService,
    private val outbox: ObjectProvider<OutboxRepository>,
    private val meterRegistry: ObjectProvider<MeterRegistry>,
) {
    private val logger = LoggerFactory.getLogger(SettlementService::class.java)

    /** Layer 2: one transaction per batch; rows stay locked until commit. */
    @Transactional
    // `now` defaults to null, not to auctionRepository.databaseNow(): Kotlin evaluates default arguments
    // in a static stub on the receiver, which is the Spring proxy here, whose fields are null.
    fun settleClaimedBatch(limit: Int, at: Instant? = null): Int {
        val now = at ?: auctionRepository.databaseNow()
        val claimed = auctionRepository.claimExpiredVickreyForSettlement(now, limit)
        var settled = 0
        for (auction in claimed) {
            try {
                val result = vickreyAuctionService.settle(auction, now) ?: continue
                outbox.ifAvailable?.append(AuctionSettled(auction.id, result.winnerId, result.finalPrice, now))
                meterRegistry.ifAvailable?.counter(MetricNames.SETTLE_TOTAL)?.increment()
                logger.info("Settled Vickrey auction {}: winner={}, finalPrice={}", auction.id, result.winnerId, result.finalPrice)
                settled++
            } catch (ex: AuctionException) {
                logger.warn("Skipped auction {}: {}", auction.id, ex.message)
            }
        }
        return settled
    }

    /** Layer 1 only (toggle off): one transaction per auction, final write is conditional. */
    @Transactional
    fun settleOne(auctionId: kotlin.uuid.Uuid): Unit? {
        // FOR UPDATE: waits for in-flight reveals (they hold FOR SHARE) before reading the revealed bids.
        val auction = auctionRepository.findByIdForUpdate(auctionId) as? example.kronyka.domain.model.VickreyAuction ?: return null
        val result = vickreyAuctionService.settle(auction, auctionRepository.databaseNow()) ?: return null
        outbox.ifAvailable?.append(AuctionSettled(auction.id, result.winnerId, result.finalPrice, Clock.System.now()))
        meterRegistry.ifAvailable?.counter(MetricNames.SETTLE_TOTAL)?.increment()
        logger.info("Settled Vickrey auction {}: winner={}, finalPrice={}", auction.id, result.winnerId, result.finalPrice)
        return Unit
    }
}
