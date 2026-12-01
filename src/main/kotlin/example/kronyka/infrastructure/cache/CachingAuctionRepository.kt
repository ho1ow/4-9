package example.kronyka.infrastructure.cache

import example.kronyka.domain.model.Auction
import example.kronyka.domain.model.AuctionPage
import example.kronyka.domain.model.AuctionStatus
import example.kronyka.domain.model.AuctionType
import example.kronyka.domain.model.VickreyAuction
import example.kronyka.domain.repository.AuctionRepository
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Cache-aside decorator for [AuctionRepository]. Owner: A (task A6).
 *
 * Reads try the cache first; writes go to the delegate and then evict.
 * With [NoOpAuctionCache] it is a pure pass-through (same behaviour as Phase 1).
 * Eviction across instances is driven by the outbox relay (A7).
 */
class CachingAuctionRepository(
    private val delegate: AuctionRepository,
    private val cache: AuctionCache,
) : AuctionRepository {

    override fun findById(id: Uuid): Auction? =
        cache.get(id) ?: delegate.findById(id)?.also(cache::put)

    override fun findAll(type: AuctionType?, status: AuctionStatus?, offset: Long, limit: Int): AuctionPage =
        // TODO(A6): cache hot list pages (page 0..9) with a short TTL (1-2 s).
        delegate.findAll(type, status, offset, limit)

    override fun save(auction: Auction) {
        delegate.save(auction)
        cache.evict(auction.id)
        cache.evictLists()
    }

    override fun findExpiredUnsettledVickreyAuctions(beforeTime: Instant, limit: Int): List<VickreyAuction> =
        delegate.findExpiredUnsettledVickreyAuctions(beforeTime, limit) // never cached

    override fun tryCompleteDutchPurchase(
        auctionId: Uuid,
        buyerId: Uuid,
        expectedVersion: Long,
        finalPrice: Long,
        now: Instant,
    ): Boolean =
        delegate.tryCompleteDutchPurchase(auctionId, buyerId, expectedVersion, finalPrice, now)
            .also { if (it) evictAll(auctionId) }

    override fun tryCancelDutchAuction(auctionId: Uuid, sellerId: Uuid, expectedVersion: Long): Boolean =
        delegate.tryCancelDutchAuction(auctionId, sellerId, expectedVersion)
            .also { if (it) evictAll(auctionId) }

    // A1: gọi thẳng repository thật vì cache có thể bị cũ
    override fun findByIdForUpdate(id: Uuid): Auction? = delegate.findByIdForUpdate(id).also { evictAll(id) }
    override fun findByIdForShare(id: Uuid): Auction? = delegate.findByIdForShare(id)

    private fun evictAll(auctionId: Uuid) {
        cache.evict(auctionId)
        cache.evictLists()
    }
}
