package example.kronyka.infrastructure.redis

import example.kronyka.infrastructure.cache.AuctionCache
import example.kronyka.infrastructure.config.FeatureFlagKeys
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.data.redis.connection.MessageListener
import org.springframework.data.redis.connection.RedisConnectionFactory
import org.springframework.data.redis.listener.ChannelTopic
import org.springframework.data.redis.listener.RedisMessageListenerContainer
import kotlin.uuid.Uuid

/**
 * A6/A7: every instance subscribes to `kronyka:events` and evicts its local cache entry, so a
 * purchase on instance 1 is not served stale by instance 2 (bounded by the cache TTL if Redis is down).
 */
@Configuration
@ConditionalOnProperty(name = [FeatureFlagKeys.CACHE], havingValue = "true")
class CacheInvalidationListener {

    @Bean
    @ConditionalOnBean(AuctionCache::class)
    fun cacheInvalidationContainer(
        connectionFactory: RedisConnectionFactory,
        auctionCache: AuctionCache,
    ): RedisMessageListenerContainer = RedisMessageListenerContainer().apply {
        setConnectionFactory(connectionFactory)
        addMessageListener(MessageListener { message, _ ->
            val id = String(message.body).substringAfter(':', "")
            runCatching { Uuid.parse(id) }.getOrNull()?.let(auctionCache::evict)
            auctionCache.evictLists()
        }, ChannelTopic(RedisKeys.EVENTS_CHANNEL))
    }
}
