package example.kronyka.infrastructure.security

import example.kronyka.domain.model.AppException
import example.kronyka.infrastructure.observability.MetricNames
import example.kronyka.presentation.dto.ErrorCode
import io.micrometer.core.instrument.MeterRegistry
import org.springframework.security.crypto.password.PasswordEncoder
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.time.Duration

/**
 * B6: Bulkhead for password hashing (BCrypt).
 *
 * Measured problem (baseline): 40 logins/s saturate 4 CPUs and starve every other request
 * (read p95 27 ms -> 31.5 s). At most [maxConcurrent] hashes run at once (CPU count - 1, so one
 * core is always left for the rest of the API); a request waits at most [maxWait] for a permit,
 * then gets 503 + Retry-After instead of joining an unbounded queue.
 */
class BoundedPasswordEncoder(
    private val delegate: PasswordEncoder,
    private val maxConcurrent: Int,
    private val maxWait: Duration,
    private val meterRegistry: MeterRegistry? = null,
) : PasswordEncoder {
    private val permits = Semaphore(maxConcurrent, true)

    override fun encode(rawPassword: CharSequence?): String? = bounded { delegate.encode(rawPassword) }

    override fun matches(rawPassword: CharSequence?, encodedPassword: String?): Boolean =
        bounded { delegate.matches(rawPassword, encodedPassword) }

    override fun upgradeEncoding(encodedPassword: String?): Boolean = delegate.upgradeEncoding(encodedPassword)

    private fun <T> bounded(block: () -> T): T {
        if (!permits.tryAcquire(maxWait.inWholeMilliseconds, TimeUnit.MILLISECONDS)) {
            meterRegistry?.counter(MetricNames.BCRYPT_REJECTED)?.increment()
            throw PasswordHashingOverloadedException()
        }
        try {
            return block()
        } finally {
            permits.release()
        }
    }
}

/** Mapped to HTTP 503 + `Retry-After` by `GlobalExceptionHandler` (B4). */
class PasswordHashingOverloadedException :
    AppException(ErrorCode.SERVICE_OVERLOADED)
