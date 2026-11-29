package example.kronyka.infrastructure.cache

import example.kronyka.domain.model.Auction
import kotlin.uuid.Uuid

/**
 * Cache port used by [CachingAuctionRepository]. Owner: A (task A6).
 * Planned implementations: Caffeine (L1, per instance) + Redis (L2, shared),
 * with Redis calls wrapped by `ResilientCall` (C6).
 * Key names: see `RedisKeys`.
 */
interface AuctionCache {
    fun get(id: Uuid): Auction?
    fun put(auction: Auction)
    fun evict(id: Uuid)
    /** Drop cached list pages (called on create/cancel/sell/settle). */
    fun evictLists()
}

/** Default implementation: caches nothing, so behaviour equals Phase 1. */
class NoOpAuctionCache : AuctionCache {
    override fun get(id: Uuid): Auction? = null
    override fun put(auction: Auction) = Unit
    override fun evict(id: Uuid) = Unit
    override fun evictLists() = Unit
}
