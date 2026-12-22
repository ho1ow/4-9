package example.kronyka.application.auction

import example.kronyka.domain.event.AuctionEvent
import example.kronyka.domain.event.AuctionSold
import example.kronyka.domain.model.AuctionStatus
import example.kronyka.domain.model.DutchAuction
import example.kronyka.domain.port.DutchPurchaseOutcome
import example.kronyka.domain.port.OpenDutchPurchaseGate
import example.kronyka.domain.repository.OutboxRepository
import example.kronyka.domain.service.AuctionService
import example.kronyka.domain.service.DutchAuctionService
import example.kronyka.domain.service.VickreyAuctionService
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.ObjectProvider
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.uuid.Uuid

class AuctionCommandServiceTest {
    private val auctionId = Uuid.random()
    private val buyerId = Uuid.random()
    private val now = Clock.System.now()
    private val finalPrice = 500L
    private val maxPrice = 600L
    private val soldAuction = DutchAuction(
        id = auctionId,
        sellerId = Uuid.random(),
        title = "Dutch auction",
        status = AuctionStatus.SOLD,
        startTime = now - 2.hours,
        endTime = now + 2.hours,
        winnerId = buyerId,
        finalPrice = finalPrice,
        version = 1L,
        createdAt = now - 2.hours,
        startPrice = 1_000L,
        floorPrice = 100L,
        stepDecrement = 100L,
        stepIntervalSeconds = 60L,
    )
    private val dutchAuctionService = mockk<DutchAuctionService>()
    private val outboxRepository = mockk<OutboxRepository>(relaxed = true)
    private val outboxProvider = mockk<ObjectProvider<OutboxRepository>> {
        every { ifAvailable } returns outboxRepository
    }
    private fun <T : Any> none(): ObjectProvider<T> = mockk { every { ifAvailable } returns null }

    // Direct purchase path: open gate, no queue; the processor writes the purchase and the outbox event.
    private val commandService = AuctionCommandService(
        auctionService = mockk<AuctionService>(),
        vickreyAuctionService = mockk<VickreyAuctionService>(),
        dutchAuctionService = dutchAuctionService,
        purchaseGate = OpenDutchPurchaseGate(),
        processor = DefaultDutchPurchaseProcessor(dutchAuctionService, outboxProvider, none()),
        queue = none(),
        outbox = outboxProvider,
        meterRegistry = none(),
    )

    @Test
    fun `buyDutch forwards max price and appends sold event`() {
        every {
            dutchAuctionService.buyNow(auctionId, buyerId, any(), maxPrice)
        } returns soldAuction

        commandService.buyDutch(auctionId, buyerId, maxPrice) shouldBe
            DutchPurchaseOutcome.Sold(auctionId, buyerId, finalPrice)

        verify(exactly = 1) {
            dutchAuctionService.buyNow(auctionId, buyerId, any(), maxPrice)
        }
        verify(exactly = 1) {
            outboxRepository.append(match<AuctionEvent> {
                it is AuctionSold &&
                    it.auctionId == auctionId &&
                    it.buyerId == buyerId &&
                    it.finalPrice == finalPrice
            })
        }
    }

    @Test
    fun `buyDutch does not append event when purchase fails`() {
        every {
            dutchAuctionService.buyNow(auctionId, buyerId, any(), maxPrice)
        } throws IllegalStateException("purchase failed")

        shouldThrow<IllegalStateException> {
            commandService.buyDutch(auctionId, buyerId, maxPrice)
        }

        verify(exactly = 0) { outboxRepository.append(any()) }
    }
}
