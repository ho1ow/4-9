package example.kronyka.infrastructure.security

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpHeaders
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.web.AuthenticationEntryPoint
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource
import org.springframework.web.filter.OncePerRequestFilter

class JwtAuthFilter(
    private val tokenProvider: JwtTokenProvider,
    private val authenticationEntryPoint: AuthenticationEntryPoint
) : OncePerRequestFilter() {
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain
    ) {
        val header = request.getHeader(HttpHeaders.AUTHORIZATION)
        if (header != null) {
            val token = header.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
                ?.substring(7)?.trim()
            val userId = token?.takeIf { it.isNotEmpty() && tokenProvider.validateToken(it) }
                ?.let(tokenProvider::getUserIdFromToken)

            if (userId == null) {
                // B5 (fixes V29): an invalid/expired token is treated as anonymous instead of being
                // rejected here. Public endpoints (login, listing) keep working; protected ones are
                // still rejected with 401 by the authorization rules and the entry point.
                SecurityContextHolder.clearContext()
                filterChain.doFilter(request, response)
                return
            }

            val authentication = UsernamePasswordAuthenticationToken(userId, null, emptyList())
            authentication.details = WebAuthenticationDetailsSource().buildDetails(request)
            val context = SecurityContextHolder.createEmptyContext()
            context.authentication = authentication
            SecurityContextHolder.setContext(context)
        }

        filterChain.doFilter(request, response)
    }
}