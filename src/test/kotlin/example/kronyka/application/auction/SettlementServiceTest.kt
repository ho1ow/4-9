package example.kronyka.application.auction

import example.kronyka.domain.event.AuctionEvent
import example.kronyka.domain.event.AuctionSettled
import example.kronyka.domain.model.AuctionStatus
import example.kronyka.domain.model.SettlementResult
import example.kronyka.domain.model.VickreyAuction
import example.kronyka.domain.repository.AuctionRepository
import example.kronyka.domain.repository.OutboxRepository
import example.kronyka.domain.service.VickreyAuctionService
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.micrometer.core.instrument.MeterRegistry
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.ObjectProvider
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

class SettlementServiceTest {
    private val auctionId = Uuid.parse("8f50e170-3f45-4fd7-9e90-3fb11f2cba30")
    private val winnerId = Uuid.parse("63bb3e5a-edba-47e0-9cb6-d856561e91e5")
    private val now = Clock.System.now()
    private val auction = VickreyAuction(
        id = auctionId,
        sellerId = Uuid.parse("09dc0047-4d86-4ec1-bf26-9797999498e4"),
        title = "Test auction",
        status = AuctionStatus.COMMIT,
        startTime = now - 3.hours,
        endTime = now - 1.hours,
        version = 1L,
        createdAt = now - 3.hours,
        reservePrice = 100L,
        commitEndTime = now - 2.hours,
        revealEndTime = now - 1.minutes,
    )
    private val result = SettlementResult(
        auctionId = auctionId,
        winnerId = winnerId,
        finalPrice = 500L,
    )

    private val auctionRepository = mockk<AuctionRepository>()
    private val vickreyAuctionService = mockk<VickreyAuctionService>()
    private val outboxRepository = mockk<OutboxRepository>(relaxed = true)
    private val outboxProvider = mockk<ObjectProvider<OutboxRepository>> {
        every { ifAvailable } returns outboxRepository
    }
    private val meterRegistryProvider = mockk<ObjectProvider<MeterRegistry>> {
        every { ifAvailable } returns null
    }
    init {
        every { auctionRepository.databaseNow() } returns now
    }

    private val settlementService = SettlementService(
        auctionRepository = auctionRepository,
        vickreyAuctionService = vickreyAuctionService,
        outbox = outboxProvider,
        meterRegistry = meterRegistryProvider,
    )

    @Test
    fun `settleOne appends an outbox event after successful settlement`() {
        every { auctionRepository.findByIdForUpdate(auctionId) } returns auction
        every { vickreyAuctionService.settle(auction, any()) } returns result

        settlementService.settleOne(auctionId) shouldBe Unit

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
    fun `settleOne does not append an event when settlement fails`() {
        every { auctionRepository.findByIdForUpdate(auctionId) } returns auction
        every { vickreyAuctionService.settle(auction, any()) } throws
            IllegalStateException("settlement failed")

        shouldThrow<IllegalStateException> {
            settlementService.settleOne(auctionId)
        }

        verify(exactly = 0) { outboxRepository.append(any()) }
    }

    @Test
    fun `settleClaimedBatch settles claimed auctions and appends their events`() {
        every { auctionRepository.claimExpiredVickreyForSettlement(now, 10) } returns listOf(auction)
        every { vickreyAuctionService.settle(auction, now) } returns result

        settlementService.settleClaimedBatch(limit = 10, at = now) shouldBe 1

        verify(exactly = 1) {
            outboxRepository.append(match<AuctionSettled> {
                it.auctionId == auctionId &&
                    it.winnerId == winnerId &&
                    it.finalPrice == 500L
            })
        }
    }

    @Test
    fun `settleClaimedBatch does not append an event when another instance settled the auction`() {
        every { auctionRepository.claimExpiredVickreyForSettlement(now, 10) } returns listOf(auction)
        every { vickreyAuctionService.settle(auction, now) } returns null

        settlementService.settleClaimedBatch(limit = 10, at = now) shouldBe 0

        verify(exactly = 0) { outboxRepository.append(any()) }
    }
}
