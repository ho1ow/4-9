package example.kronyka.infrastructure.cache

import example.kronyka.domain.model.AuctionStatus
import example.kronyka.domain.model.AuctionType
import example.kronyka.domain.model.DutchAuction
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.uuid.Uuid

class CaffeineAuctionCacheTest {
    @Test
    fun `A6 concurrent misses for the same auction trigger a single database load`() {
        val cache = CaffeineAuctionCache(Duration.ofSeconds(5), Duration.ofSeconds(1), null)
        val now = Clock.System.now()
        val auction = DutchAuction(
            id = Uuid.random(), sellerId = Uuid.random(), title = "flash", type = AuctionType.DUTCH,
            status = AuctionStatus.ACTIVE, startTime = now, endTime = now + 1.hours, version = 0, createdAt = now,
            startPrice = 1_000, floorPrice = 10, stepDecrement = 1, stepIntervalSeconds = 60,
        )
        val loads = AtomicInteger()
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(50)
        val results = (1..50).map {
            pool.submit<Uuid?> {
                start.await()
                cache.getOrLoad(auction.id) { loads.incrementAndGet(); Thread.sleep(100); auction }?.id
            }
        }
        start.countDown()
        results.map { it.get(5, TimeUnit.SECONDS) }.toSet() shouldBe setOf(auction.id)
        loads.get() shouldBe 1
        pool.shutdown()
    }
}
