package example.kronyka.infrastructure.config

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class FeatureFlagsTest {
    @Test
    fun `all phase 2 toggles are off by default so phase 1 behaviour is kept`() {
        val flags = FeatureFlags()
        listOf(
            flags.keyset, flags.cache, flags.outbox, flags.settleSkipLocked,
            flags.bulkhead, flags.dutchGate, flags.circuitBreaker, flags.readReplica,
        ).forEach { it.enabled shouldBe false }
    }
}
