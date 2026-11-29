package example.kronyka.infrastructure.security

import io.micrometer.core.instrument.MeterRegistry
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Value
import kotlin.time.Duration.Companion.milliseconds

import example.kronyka.presentation.dto.ApiResponse
import example.kronyka.presentation.dto.ErrorCode
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.core.userdetails.UserDetailsService
import org.springframework.security.core.userdetails.UsernameNotFoundException
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.web.AuthenticationEntryPoint
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter
import tools.jackson.databind.ObjectMapper

@Configuration
class SecurityConfig {

    /** B6: wrap BCrypt in a bulkhead when `kronyka.feature.bulkhead.enabled=true`. */
    @Bean
    fun passwordEncoder(
        @Value("\${kronyka.feature.bulkhead.enabled:false}") bulkheadEnabled: Boolean,
        @Value("\${kronyka.bulkhead.bcrypt.max-concurrent:0}") maxConcurrent: Int,
        @Value("\${kronyka.bulkhead.bcrypt.max-wait-ms:1000}") maxWaitMs: Long,
        meterRegistry: ObjectProvider<MeterRegistry>,
    ): PasswordEncoder {
        val bcrypt = BCryptPasswordEncoder()
        if (!bulkheadEnabled) return bcrypt
        val permits = if (maxConcurrent > 0) maxConcurrent
        else (Runtime.getRuntime().availableProcessors() - 1).coerceAtLeast(1)
        return BoundedPasswordEncoder(bcrypt, permits, maxWaitMs.milliseconds, meterRegistry.ifAvailable)
    }

    @Bean
    fun userDetailsService(): UserDetailsService = UserDetailsService { username ->
        throw UsernameNotFoundException("User $username not found via in-memory provider; use stateless JWT authentication.")
    }

    @Bean
    fun securityFilterChain(
        http: HttpSecurity,
        tokenProvider: JwtTokenProvider,
        objectMapper: ObjectMapper
    ): SecurityFilterChain {
        val entryPoint = AuthenticationEntryPoint { _, response, _ ->
            response.status = ErrorCode.UNAUTHENTICATED.httpStatus.value()
            response.contentType = MediaType.APPLICATION_JSON_VALUE
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
            response.writer.write(objectMapper.writeValueAsString(ApiResponse.error<Unit>(ErrorCode.UNAUTHENTICATED)))
        }

        http
            // Bearer tokens are sent explicitly in headers, not in browser cookies.
            .csrf { it.disable() }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .requestCache { it.disable() }
            .exceptionHandling { it.authenticationEntryPoint(entryPoint) }
            .addFilterBefore(JwtAuthFilter(tokenProvider, entryPoint), UsernamePasswordAuthenticationFilter::class.java)
            .authorizeHttpRequests {
                it.requestMatchers(HttpMethod.POST, "/api/auth/register", "/api/auth/login").permitAll()
                it.requestMatchers(HttpMethod.GET, "/api/auctions", "/api/auctions/{id}", "/api/auctions/{id}/price", "/api/auctions/{id}/price/stream").permitAll()
                it.requestMatchers(
                    "/scalar",
                    "/scalar/**",
                    "/v3/api-docs",
                    "/v3/api-docs/**",
                    "/v3/api-docs.yaml",
                    "/actuator/health",
                    "/actuator/health/**",
                    "/actuator/info",
                    // C7: scraped by Prometheus inside the compose network; the gateway (B7)
                    // returns 404 for every /actuator path except health.
                    "/actuator/prometheus"
                ).permitAll()
                it.anyRequest().authenticated()
            }

        return http.build()
    }
}
