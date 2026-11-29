package example.kronyka.infrastructure.scheduler

import example.kronyka.application.auction.SettlementService
import example.kronyka.domain.repository.AuctionRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import kotlin.time.Clock

@Component
@ConditionalOnProperty(
    prefix = "kronyka.auction.settlement",
    name = ["enabled"],
    havingValue = "true",
    matchIfMissing = true
)
class VickreySettlementScheduler(
    private val auctionRepository: AuctionRepository,
    private val settlementService: SettlementService,
    @Value("\${kronyka.auction.settlement.batch-size:50}") private val batchSize: Int,
    @Value("\${kronyka.feature.settle-skip-locked.enabled:false}") private val skipLocked: Boolean,
) {
    private val logger = LoggerFactory.getLogger(VickreySettlementScheduler::class.java)

    /**
     * V30: `initialDelay` lets schema generation finish before the first run.
     * A8: with `settle-skip-locked` each instance claims a disjoint batch; otherwise the Phase 1
     * scan is kept but every write is conditional, so a duplicate run cannot double-settle.
     */
    @Scheduled(
        fixedDelayString = "\${kronyka.auction.settlement.fixed-delay-ms:5000}",
        initialDelayString = "\${kronyka.auction.settlement.initial-delay-ms:5000}"
    )
    fun settleExpiredAuctions() {
        if (skipLocked) {
            // Drain in batches until no due auction is left for this instance.
            while (settlementService.settleClaimedBatch(batchSize) == batchSize) Unit
            return
        }
        val expiredAuctions = auctionRepository.findExpiredUnsettledVickreyAuctions(Clock.System.now(), batchSize)
        if (expiredAuctions.isEmpty()) return
        logger.info("Found {} expired Vickrey auction(s) to settle", expiredAuctions.size)
        for (auction in expiredAuctions) {
            try {
                settlementService.settleOne(auction.id)
            } catch (ex: Exception) {
                logger.error("Failed to settle Vickrey auction {}: {}", auction.id, ex.message, ex)
            }
        }
    }
}
