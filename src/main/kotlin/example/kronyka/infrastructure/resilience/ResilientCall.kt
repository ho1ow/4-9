package example.kronyka.infrastructure.resilience

import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/**
 * Wrapper for calls to optional infrastructure (Redis). Owner: C (task C6).
 * A (cache) and C (Dutch gate) MUST call Redis through this, never directly,
 * so a Redis outage degrades to the database path instead of failing requests.
 */
interface ResilientCall {
    fun <T> call(name: String, fallback: () -> T, block: () -> T): T
}

/**
 * Default: try once, fall back on any exception.
 * TODO(C6): replace with Resilience4j CircuitBreaker (open after N failures, half-open probe)
 * when `kronyka.feature.circuit-breaker.enabled=true`, and export state as a metric.
 */
class FallbackOnErrorCall : ResilientCall {
    private val logger = LoggerFactory.getLogger(FallbackOnErrorCall::class.java)

    override fun <T> call(name: String, fallback: () -> T, block: () -> T): T =
        try {
            block()
        } catch (ex: Exception) {
            logger.warn("Call '{}' failed, using fallback: {}", name, ex.message)
            fallback()
        }
}

@Configuration
class ResilienceConfig {
    @Bean
    @ConditionalOnMissingBean
    fun resilientCall(): ResilientCall = FallbackOnErrorCall()
}
