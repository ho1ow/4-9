package example.kronyka.infrastructure.config

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.beans.factory.annotation.Value
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter

/**
 * B4 (V8): defence in depth behind the gateway's `client_max_body_size`. Requests whose declared
 * body is larger than [maxBytes] are rejected with 413 before any parsing or BCrypt work.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class RequestSizeLimitFilter(
    @Value("\${kronyka.http.max-body-bytes:65536}") private val maxBytes: Long,
) : OncePerRequestFilter() {
    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, filterChain: FilterChain) {
        if (request.contentLengthLong > maxBytes) {
            response.status = HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE
            response.contentType = MediaType.APPLICATION_JSON_VALUE
            response.writer.write("""{"code":1013,"message":"Request body too large"}""")
            return
        }
        filterChain.doFilter(request, response)
    }
}
