package example.kronyka.infrastructure.security

import example.kronyka.domain.model.User
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import tools.jackson.databind.ObjectMapper
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.time.Clock
import kotlin.uuid.Uuid

/**
 * HS256 JWT.
 *
 * B1 (V0, Java4Shell CVE-2026-114938): the HMAC is verified over the raw `header.payload`
 * string BEFORE any Base64 decoding, and token length is bounded, so an unauthenticated request
 * can no longer reach the Base64 decoder with attacker-controlled input.
 * B2 (V1): there is no default secret; startup fails if `jwt.secret` is missing, shorter than
 * 32 bytes, or equal to the value that used to be published in the repository.
 */
@Component
class JwtTokenProvider(
    private val objectMapper: ObjectMapper,
    @Value("\${jwt.secret}")
    secret: String,
    @Value("\${jwt.expiration:86400}")
    val validityInSeconds: Long = 86400
) {
    private val base64UrlEncoder = Base64.getUrlEncoder().withoutPadding()
    private val base64UrlDecoder = Base64.getUrlDecoder()
    private val secretKey: SecretKeySpec

    init {
        val bytes = secret.toByteArray(StandardCharsets.UTF_8)
        check(bytes.size >= MIN_SECRET_BYTES) { "jwt.secret must be at least $MIN_SECRET_BYTES bytes" }
        check(secret !in KNOWN_PUBLIC_SECRETS) { "jwt.secret uses a value published in the repository; set JWT_SECRET" }
        secretKey = SecretKeySpec(bytes, "HmacSHA256")
    }

    fun generateToken(user: User): String {
        val now = Clock.System.now().epochSeconds
        val exp = now + validityInSeconds

        val headerMap = mapOf("alg" to "HS256", "typ" to "JWT")
        val payloadMap = mapOf(
            "sub" to user.id.toString(),
            "username" to user.username,
            "iat" to now,
            "exp" to exp
        )

        val headerEncoded = base64UrlEncoder.encodeToString(objectMapper.writeValueAsBytes(headerMap))
        val payloadEncoded = base64UrlEncoder.encodeToString(objectMapper.writeValueAsBytes(payloadMap))

        val content = "$headerEncoded.$payloadEncoded"
        return "$content.${sign(content)}"
    }

    fun validateToken(token: String): Boolean {
        return try {
            if (token.length > MAX_TOKEN_LENGTH) return false
            val parts = token.split(".")
            if (parts.size != 3 || parts.any { it.isEmpty() || !it.all(::isBase64UrlChar) }) return false

            // 1. Authenticate first, on the raw strings (no decoding of untrusted data yet).
            val expectedSignature = sign("${parts[0]}.${parts[1]}")
            if (!MessageDigest.isEqual(
                    expectedSignature.toByteArray(StandardCharsets.US_ASCII),
                    parts[2].toByteArray(StandardCharsets.US_ASCII)
                )
            ) return false

            // 2. Only signed content is decoded.
            val header = objectMapper.readTree(base64UrlDecoder.decode(parts[0]))
            if (header.get("alg")?.asString() != "HS256") return false

            val payload = objectMapper.readTree(base64UrlDecoder.decode(parts[1]))
            val exp = payload.get("exp")?.asLong() ?: return false
            Clock.System.now().epochSeconds < exp && getUserIdFromToken(token) != null
        } catch (_: Exception) {
            false
        }
    }

    /** Call only after [validateToken] returned true. */
    fun getUserIdFromToken(token: String): Uuid? = claim(token, "sub")?.let { runCatching { Uuid.parse(it) }.getOrNull() }

    /** Call only after [validateToken] returned true. */
    fun getUsernameFromToken(token: String): String? = claim(token, "username")

    private fun claim(token: String, name: String): String? = try {
        val parts = token.split(".")
        if (parts.size != 3 || token.length > MAX_TOKEN_LENGTH) null
        else objectMapper.readTree(base64UrlDecoder.decode(parts[1])).get(name)?.asString()
    } catch (_: Exception) {
        null
    }

    private fun sign(content: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(secretKey)
        return base64UrlEncoder.encodeToString(mac.doFinal(content.toByteArray(StandardCharsets.UTF_8)))
    }

    private fun isBase64UrlChar(c: Char): Boolean =
        c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c == '-' || c == '_'

    companion object {
        const val MIN_SECRET_BYTES = 32
        const val MAX_TOKEN_LENGTH = 2048
        private val KNOWN_PUBLIC_SECRETS = setOf(
            "kronyka-default-super-secret-hmac-sha256-key-32-chars-minimum!",
        )
    }
}
