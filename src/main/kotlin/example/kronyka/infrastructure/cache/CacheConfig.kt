package example.kronyka.infrastructure.cache

import example.kronyka.domain.repository.AuctionRepository
import example.kronyka.infrastructure.config.FeatureFlagKeys
import example.kronyka.infrastructure.persistence.ExposedAuctionRepository
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Primary

/**
 * Wires the cache decorator when `kronyka.feature.cache.enabled=true`. Owner: A (task A6).
 */
@Configuration
@ConditionalOnProperty(name = [FeatureFlagKeys.CACHE], havingValue = "true")
class CacheConfig {

    @Bean
    fun auctionCache(): AuctionCache =
        // TODO(A6): replace with a Caffeine (L1) + Redis (L2) implementation.
        NoOpAuctionCache()

    @Bean
    @Primary
    fun cachingAuctionRepository(
        exposedAuctionRepository: ExposedAuctionRepository,
        auctionCache: AuctionCache,
    ): AuctionRepository = CachingAuctionRepository(exposedAuctionRepository, auctionCache)
}
