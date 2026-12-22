package example.kronyka.infrastructure.resilience

import example.kronyka.infrastructure.config.FeatureFlagKeys
import example.kronyka.infrastructure.observability.MetricNames
import io.github.resilience4j.circuitbreaker.CallNotPermittedException
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry
import io.micrometer.core.instrument.Gauge
import io.micrometer.core.instrument.MeterRegistry
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Duration

/**
 * Wrapper for calls to optional infrastructure (Redis). Owner: C (task C6).
 * A (cache) and C (Dutch gate) call Redis only through this, so a Redis outage degrades
 * to the database path instead of failing requests.
 */
interface ResilientCall {
    fun <T> call(name: String, fallback: () -> T, block: () -> T): T
}

/** Toggle off: try once, fall back on any exception (every call still waits for the timeout). */
class FallbackOnErrorCall(private val meterRegistry: MeterRegistry?) : ResilientCall {
    private val logger = LoggerFactory.getLogger(FallbackOnErrorCall::class.java)

    override fun <T> call(name: String, fallback: () -> T, block: () -> T): T =
        try {
            block()
        } catch (ex: Exception) {
            logger.warn("Call '{}' failed, using fallback: {}", name, ex.message)
            meterRegistry?.counter(MetricNames.REDIS_FALLBACK, "call", name)?.increment()
            fallback()
        }
}

/**
 * C6: Resilience4j circuit breaker per call name. After 50% failures (or calls slower than 500 ms)
 * over the last 20 calls the breaker opens for 5 s: calls go straight to the fallback without waiting for Redis timeouts.
 */
class CircuitBreakerCall(private val meterRegistry: MeterRegistry?) : ResilientCall {
    private val logger = LoggerFactory.getLogger(CircuitBreakerCall::class.java)
    private val gauges = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val registry = CircuitBreakerRegistry.of(
        CircuitBreakerConfig.custom()
            .slidingWindowSize(20)
            .minimumNumberOfCalls(5)
            .failureRateThreshold(50f)
            .slowCallDurationThreshold(Duration.ofMillis(500))   // 200 ms opened the circuit under a flash burst (measured)
            .slowCallRateThreshold(80f)
            .waitDurationInOpenState(Duration.ofSeconds(5))
            .permittedNumberOfCallsInHalfOpenState(3)
            .build()
    )

    override fun <T> call(name: String, fallback: () -> T, block: () -> T): T {
        val breaker = registry.circuitBreaker(name)
        if (gauges.add(name)) registerGauge(name)
        return try {
            breaker.executeSupplier(block)
        } catch (ex: CallNotPermittedException) {
            meterRegistry?.counter(MetricNames.REDIS_FALLBACK, "call", name)?.increment()
            fallback()
        } catch (ex: Exception) {
            logger.warn("Call '{}' failed ({}), using fallback", name, ex.javaClass.simpleName)
            meterRegistry?.counter(MetricNames.REDIS_FALLBACK, "call", name)?.increment()
            fallback()
        }
    }

    private fun registerGauge(name: String) {
        val registry = meterRegistry ?: return
        Gauge.builder(MetricNames.CIRCUIT_STATE, java.util.function.Supplier<Number> { stateValue(name) })
            .tag("call", name)
            .description("0=closed 1=half-open 2=open")
            .register(registry)
    }

    private fun stateValue(name: String): Double = when (registry.circuitBreaker(name).state) {
        io.github.resilience4j.circuitbreaker.CircuitBreaker.State.OPEN,
        io.github.resilience4j.circuitbreaker.CircuitBreaker.State.FORCED_OPEN -> 2.0
        io.github.resilience4j.circuitbreaker.CircuitBreaker.State.HALF_OPEN -> 1.0
        else -> 0.0
    }
}

@Configuration
class ResilienceConfig {
    @Bean
    @ConditionalOnProperty(name = [FeatureFlagKeys.CIRCUIT_BREAKER], havingValue = "true")
    fun circuitBreakerCall(meterRegistry: ObjectProvider<MeterRegistry>): ResilientCall =
        CircuitBreakerCall(meterRegistry.ifAvailable)

    @Bean
    @ConditionalOnMissingBean(ResilientCall::class)
    fun resilientCall(meterRegistry: ObjectProvider<MeterRegistry>): ResilientCall =
        FallbackOnErrorCall(meterRegistry.ifAvailable)
}
