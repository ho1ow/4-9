package example.kronyka.infrastructure.cache

import example.kronyka.domain.repository.FakeAuctionRepository
import example.kronyka.domain.service.DutchAuctionService
import example.kronyka.domain.service.DutchPriceCalculator
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.uuid.Uuid

class CachingAuctionRepositoryTest {
    @Test
    fun `with NoOpAuctionCache the decorator is a pure pass-through`() {
        val delegate = FakeAuctionRepository()
        val repository = CachingAuctionRepository(delegate, NoOpAuctionCache())
        val service = DutchAuctionService(repository, DutchPriceCalculator())
        val now = Clock.System.now()

        val created = service.createDutchAuction(
            sellerId = Uuid.random(),
            title = "Pass-through",
            startPrice = 1_000,
            floorPrice = 100,
            stepDecrement = 100,
            stepIntervalSeconds = 60,
            startTime = now,
            endTime = now + 1.hours,
        )

        repository.findById(created.id).shouldNotBeNull().id shouldBe created.id
        repository.findAll(null, null, 0, 10).total shouldBe delegate.findAll(null, null, 0, 10).total
    }
}
