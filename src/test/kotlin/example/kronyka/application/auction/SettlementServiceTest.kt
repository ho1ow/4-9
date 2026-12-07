package example.kronyka.application.auction

import example.kronyka.domain.event.AuctionEvent
import example.kronyka.domain.event.AuctionSettled
import example.kronyka.domain.model.SettlementResult
import example.kronyka.domain.repository.OutboxRepository
import example.kronyka.domain.service.VickreyAuctionService
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.ObjectProvider
import kotlin.uuid.Uuid

class SettlementServiceTest {
    private val auctionId = Uuid.parse("8f50e170-3f45-4fd7-9e90-3fb11f2cba30")
    private val winnerId = Uuid.parse("63bb3e5a-edba-47e0-9cb6-d856561e91e5")
    private val auctionService = mockk<VickreyAuctionService>()
    private val outboxRepository = mockk<OutboxRepository>(relaxed = true)
    private val outboxProvider = mockk<ObjectProvider<OutboxRepository>>()
    private val settlementService = SettlementService(auctionService, outboxProvider)

    @Test
    fun `successful settlement appends an outbox event`() {
        val result = SettlementResult(
            auctionId = auctionId,
            winnerId = winnerId,
            finalPrice = 500L,
        )
        every { auctionService.settleAuction(auctionId) } returns result
        every { outboxProvider.ifAvailable } returns outboxRepository

        settlementService.settleAuction(auctionId) shouldBe result

        verify(exactly = 1) {
            outboxRepository.append(match<AuctionEvent> {
                it is AuctionSettled &&
                    it.auctionId == auctionId &&
                    it.winnerId == winnerId &&
                    it.finalPrice == 500L
            })
        }
    }

    @Test
    fun `failed settlement does not append an outbox event`() {
        every { auctionService.settleAuction(auctionId) } throws IllegalStateException("settlement failed")

        shouldThrow<IllegalStateException> {
            settlementService.settleAuction(auctionId)
        }

        verify(exactly = 0) { outboxRepository.append(any()) }
    }
}
