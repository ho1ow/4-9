package example.kronyka.application

import example.kronyka.application.auction.AuctionCommandService
import example.kronyka.application.auction.DefaultDutchPurchaseProcessor
import example.kronyka.domain.model.DutchPurchaseConflictException
import example.kronyka.domain.model.InvalidAuctionStateException
import example.kronyka.domain.port.DutchPurchaseGate
import example.kronyka.domain.service.AuctionService
import example.kronyka.domain.service.DutchAuctionService
import example.kronyka.domain.service.VickreyAuctionService
import io.kotest.assertions.throwables.shouldThrow
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.ObjectProvider
import kotlin.uuid.Uuid

class AuctionCommandServiceTest {
    private val dutch = mockk<DutchAuctionService>(relaxed = true)
    private val gate = mockk<DutchPurchaseGate>(relaxed = true)

    private fun service() = AuctionCommandService(
        mockk<AuctionService>(), mockk<VickreyAuctionService>(), dutch, gate,
        DefaultDutchPurchaseProcessor(dutch, emptyProvider(), emptyProvider()),
        emptyProvider(), emptyProvider(), emptyProvider(),
    )

    @Test
    fun `C5 losers are rejected by the gate without touching the purchase path`() {
        every { gate.active } returns true
        every { gate.tryAcquire(any(), any()) } returns false
        val id = Uuid.random()

        shouldThrow<DutchPurchaseConflictException> { service().buyDutch(id, Uuid.random()) }
        verify(exactly = 0) { dutch.buyNow(any(), any(), any(), any()) }
    }

    @Test
    fun `C5 the gate re-opens when the purchase fails for a reason other than a conflict`() {
        every { gate.active } returns true
        every { gate.tryAcquire(any(), any()) } returns true
        every { gate.release(any()) } just runs
        every { dutch.buyNow(any(), any(), any(), any()) } throws InvalidAuctionStateException("closed")
        val id = Uuid.random()

        shouldThrow<InvalidAuctionStateException> { service().buyDutch(id, Uuid.random()) }
        verify(exactly = 1) { gate.release(id) }
    }

    @Test
    fun `C5 the gate stays closed after a database conflict (already sold)`() {
        every { gate.active } returns true
        every { gate.tryAcquire(any(), any()) } returns true
        every { dutch.buyNow(any(), any(), any(), any()) } throws DutchPurchaseConflictException()
        val id = Uuid.random()

        shouldThrow<DutchPurchaseConflictException> { service().buyDutch(id, Uuid.random()) }
        verify(exactly = 0) { gate.release(id) }
    }

    private fun <T : Any> emptyProvider(): ObjectProvider<T> = object : ObjectProvider<T> {
        override fun getObject(): T = throw NoSuchElementException()
        override fun getObject(vararg args: Any?): T = throw NoSuchElementException()
        override fun getIfAvailable(): T? = null
        override fun getIfUnique(): T? = null
    }
}
