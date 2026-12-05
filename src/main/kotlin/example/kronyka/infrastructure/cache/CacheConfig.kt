package example.kronyka.infrastructure.cache

import example.kronyka.domain.repository.AuctionRepository
import example.kronyka.infrastructure.config.FeatureFlagKeys
import example.kronyka.infrastructure.persistence.ExposedAuctionRepository
import io.micrometer.core.instrument.MeterRegistry
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Primary
import java.time.Duration

/**
 * Wires the cache decorator when `kronyka.feature.cache.enabled=true`. Owner: A (task A6).
 */
@Configuration
@ConditionalOnProperty(name = [FeatureFlagKeys.CACHE], havingValue = "true")
class CacheConfig {

    @Bean
    fun auctionCache(
        @Value("\${kronyka.cache.detail-ttl-ms:5000}") detailTtlMs: Long,
        @Value("\${kronyka.cache.list-ttl-ms:1000}") listTtlMs: Long,
        meterRegistry: ObjectProvider<MeterRegistry>,
    ): AuctionCache = CaffeineAuctionCache(
        Duration.ofMillis(detailTtlMs), Duration.ofMillis(listTtlMs), meterRegistry.ifAvailable
    )

    @Bean
    @Primary
    fun cachingAuctionRepository(
        exposedAuctionRepository: ExposedAuctionRepository,
        auctionCache: AuctionCache,
    ): AuctionRepository = CachingAuctionRepository(exposedAuctionRepository, auctionCache)
}
