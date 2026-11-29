package example.kronyka.infrastructure.security

import example.kronyka.domain.model.AppException
import example.kronyka.presentation.dto.ErrorCode
import org.springframework.security.crypto.password.PasswordEncoder
import kotlin.time.Duration

/**
 * Bulkhead for password hashing (BCrypt). Owner: B (task B6).
 *
 * Measured problem (baseline): 40 logins/s saturate 4 CPUs and starve every other request
 * (read p95 27 ms -> 31.5 s). Limit concurrent hashes to [maxConcurrent] (CPU count - 1),
 * wait at most [maxWait] for a permit, otherwise throw [PasswordHashingOverloadedException] (-> 503).
 *
 * Wiring (B): in `SecurityConfig.passwordEncoder()`, wrap `BCryptPasswordEncoder()` when
 * `kronyka.feature.bulkhead.enabled=true`. Currently a pass-through and not wired.
 */
class BoundedPasswordEncoder(
    private val delegate: PasswordEncoder,
    private val maxConcurrent: Int,
    private val maxWait: Duration,
) : PasswordEncoder {

    override fun encode(rawPassword: CharSequence?): String? =
        // TODO(B6): acquire a Semaphore(maxConcurrent) permit with tryAcquire(maxWait), release in finally.
        delegate.encode(rawPassword)

    override fun matches(rawPassword: CharSequence?, encodedPassword: String?): Boolean =
        // TODO(B6): same permit logic as encode; also see V5 (dummy hash for unknown users in AuthServiceImpl).
        delegate.matches(rawPassword, encodedPassword)
}

/** Mapped to HTTP 503 + `Retry-After` by `GlobalExceptionHandler` (B4). */
class PasswordHashingOverloadedException :
    AppException(ErrorCode.SERVICE_OVERLOADED)
