package example.kronyka.application.auction

import example.kronyka.domain.event.AuctionSettled
import example.kronyka.domain.model.SettlementResult
import example.kronyka.domain.repository.OutboxRepository
import example.kronyka.domain.service.VickreyAuctionService
import org.springframework.beans.factory.ObjectProvider
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import kotlin.time.Clock
import kotlin.uuid.Uuid

@Service
class SettlementService(
    private val vickreyAuctionService: VickreyAuctionService,
    private val outbox: ObjectProvider<OutboxRepository>,
) {
    @Transactional
    fun settleAuction(auctionId: Uuid): SettlementResult {
        val result = vickreyAuctionService.settleAuction(auctionId)
        outbox.ifAvailable?.append(
            AuctionSettled(
                auctionId = result.auctionId,
                winnerId = result.winnerId,
                finalPrice = result.finalPrice,
                occurredAt = Clock.System.now(),
            )
        )
        return result
    }
}
