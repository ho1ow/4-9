package example.kronyka.infrastructure.cache

import example.kronyka.domain.model.Auction
import example.kronyka.domain.model.AuctionPage
import kotlin.uuid.Uuid

/**
 * Cache port used by [CachingAuctionRepository]. Owner: A (task A6).
 * Implementation: Caffeine per instance ([CaffeineAuctionCache]); cross-instance eviction is
 * pushed through Redis pub/sub by the outbox relay (A7).
 */
interface AuctionCache {
    fun get(id: Uuid): Auction?

    /**
     * Single-flight read: concurrent misses for the same id share ONE [loader] call.
     * Measured: a flash sale on a not-yet-cached auction sent 500 concurrent SELECTs to a pool of 10.
     */
    fun getOrLoad(id: Uuid, loader: () -> Auction?): Auction? = get(id) ?: loader()?.also(::put)

    fun put(auction: Auction)
    fun evict(id: Uuid)
    fun getPage(key: String): AuctionPage?
    fun putPage(key: String, page: AuctionPage)
    /** Drop cached list pages (called on create/cancel/sell/settle). */
    fun evictLists()
}

/** Default implementation: caches nothing, so behaviour equals Phase 1. */
class NoOpAuctionCache : AuctionCache {
    override fun get(id: Uuid): Auction? = null
    override fun put(auction: Auction) = Unit
    override fun evict(id: Uuid) = Unit
    override fun getPage(key: String): AuctionPage? = null
    override fun putPage(key: String, page: AuctionPage) = Unit
    override fun evictLists() = Unit
}
