package example.kronyka.infrastructure.redis

import example.kronyka.infrastructure.resilience.ResilientCall
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.springframework.data.redis.core.StringRedisTemplate
import java.time.Duration
import kotlin.uuid.Uuid

class RedisDutchPurchaseGateTest {
    private val redis = mockk<StringRedisTemplate>()
    private val calls = object : ResilientCall {
        override fun <T> call(name: String, fallback: () -> T, block: () -> T): T = block()
    }

    @Test
    fun `a busy gate does not mark the auction sold locally`() {
        every { redis.opsForValue().setIfAbsent(any<String>(), any<String>(), any<Duration>()) } returnsMany listOf(false, true)
        val gate = RedisDutchPurchaseGate(redis, calls)
        val auction = Uuid.random()

        gate.tryAcquire(auction, Uuid.random()) shouldBe false
        gate.tryAcquire(auction, Uuid.random()) shouldBe true
        verify(exactly = 2) { redis.opsForValue().setIfAbsent(any<String>(), any<String>(), any<Duration>()) }

        gate.markSold(auction)
        gate.tryAcquire(auction, Uuid.random()) shouldBe false
        verify(exactly = 2) { redis.opsForValue().setIfAbsent(any<String>(), any<String>(), any<Duration>()) }
    }
}
