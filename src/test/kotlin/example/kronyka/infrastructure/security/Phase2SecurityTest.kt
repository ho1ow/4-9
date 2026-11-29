package example.kronyka.infrastructure.security

import example.kronyka.domain.model.User
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.springframework.security.crypto.password.PasswordEncoder
import tools.jackson.databind.json.JsonMapper
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid

class Phase2SecurityTest {
    private val mapper = JsonMapper.builder().build()
    private val secret = "unit-test-secret-0123456789-abcdefghij"
    private val provider = JwtTokenProvider(mapper, secret, 3600)
    private val user = User(Uuid.random(), "alice", "hash", "Alice", Clock.System.now())

    @Test
    fun `B2 startup fails without a strong secret`() {
        shouldThrow<IllegalStateException> { JwtTokenProvider(mapper, "short", 3600) }
        shouldThrow<IllegalStateException> {
            JwtTokenProvider(mapper, "kronyka-default-super-secret-hmac-sha256-key-32-chars-minimum!", 3600)
        }
    }

    @Test
    fun `B1 valid token passes, oversized or non base64url tokens are rejected before decoding`() {
        val token = provider.generateToken(user)
        provider.validateToken(token) shouldBe true
        provider.validateToken("A".repeat(JwtTokenProvider.MAX_TOKEN_LENGTH + 1)) shouldBe false
        provider.validateToken("AAAA=.AAAA.AAAA") shouldBe false
        // A forged header that would need decoding is never decoded: the HMAC check fails first.
        val parts = token.split(".")
        provider.validateToken("${"A".repeat(64)}=.${parts[1]}.${parts[2]}") shouldBe false
    }

    @Test
    fun `B6 bulkhead rejects instead of queueing when all permits are busy`() {
        val release = CountDownLatch(1)
        val slow = object : PasswordEncoder {
            override fun encode(rawPassword: CharSequence?): String { release.await(5, TimeUnit.SECONDS); return "x" }
            override fun matches(rawPassword: CharSequence?, encodedPassword: String?): Boolean = encode(rawPassword) == encodedPassword
        }
        val bounded = BoundedPasswordEncoder(slow, maxConcurrent = 1, maxWait = 50.milliseconds)
        val pool = Executors.newSingleThreadExecutor()
        val inFlight = pool.submit<String?> { bounded.encode("p") }
        Thread.sleep(100)
        shouldThrow<PasswordHashingOverloadedException> { bounded.encode("q") }
        release.countDown()
        inFlight.get(5, TimeUnit.SECONDS) shouldBe "x"
        pool.shutdown()
    }
}
