package example.kronyka.infrastructure.cache

import example.kronyka.domain.model.Auction
import example.kronyka.domain.model.AuctionCursor
import example.kronyka.domain.model.AuctionPage
import example.kronyka.domain.model.AuctionStatus
import example.kronyka.domain.model.AuctionType
import example.kronyka.domain.model.DutchAuction
import example.kronyka.domain.model.VickreyAuction
import example.kronyka.domain.repository.AuctionRepository
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Cache-aside decorator for [AuctionRepository]. Owner: A (task A6).
 *
 * Only plain reads are cached. Every locking / conditional method is delegated as-is: the
 * interface defaults would otherwise call this decorator's cached [findById].
 * Writes evict locally; other instances are evicted through the outbox relay (A7).
 */
class CachingAuctionRepository(
    private val delegate: AuctionRepository,
    private val cache: AuctionCache,
) : AuctionRepository {

    override fun findById(id: Uuid): Auction? = cache.getOrLoad(id) { delegate.findById(id) }

    override fun findAll(type: AuctionType?, status: AuctionStatus?, offset: Long, limit: Int): AuctionPage {
        val key = "${type}|${status}|${offset}|${limit}"
        return cache.getPage(key) ?: delegate.findAll(type, status, offset, limit).also { cache.putPage(key, it) }
    }

    override fun findPageAfter(type: AuctionType?, status: AuctionStatus?, after: AuctionCursor?, limit: Int): List<Auction> =
        delegate.findPageAfter(type, status, after, limit)

    override fun save(auction: Auction) {
        delegate.save(auction)
        evictAll(auction.id)
    }

    override fun findExpiredUnsettledVickreyAuctions(beforeTime: Instant, limit: Int): List<VickreyAuction> =
        delegate.findExpiredUnsettledVickreyAuctions(beforeTime, limit)

    override fun tryCompleteDutchPurchase(
        auctionId: Uuid, buyerId: Uuid, expectedVersion: Long, finalPrice: Long, now: Instant,
    ): Boolean =
        delegate.tryCompleteDutchPurchase(auctionId, buyerId, expectedVersion, finalPrice, now)
            .also { if (it) evictAll(auctionId) }

    override fun tryCancelDutchAuction(auctionId: Uuid, sellerId: Uuid, expectedVersion: Long): Boolean =
        delegate.tryCancelDutchAuction(auctionId, sellerId, expectedVersion)
            .also { if (it) evictAll(auctionId) }

    // ---- never cached: locks and conditional updates go straight to the database
    override fun findByIdForUpdate(id: Uuid): Auction? = delegate.findByIdForUpdate(id).also { evictAll(id) }
    override fun findByIdForShare(id: Uuid): Auction? = delegate.findByIdForShare(id)
    override fun databaseNow(): Instant = delegate.databaseNow()

    override fun claimExpiredVickreyForSettlement(beforeTime: Instant, limit: Int): List<VickreyAuction> =
        delegate.claimExpiredVickreyForSettlement(beforeTime, limit)

    override fun markSettled(auctionId: Uuid, winnerId: Uuid?, finalPrice: Long?, secondBidderId: Uuid?): Boolean =
        delegate.markSettled(auctionId, winnerId, finalPrice, secondBidderId).also { if (it) evictAll(auctionId) }

    override fun completeDutchPurchase(
        auctionId: Uuid, buyerId: Uuid, expectedVersion: Long, finalPrice: Long, now: Instant,
    ): DutchAuction? =
        delegate.completeDutchPurchase(auctionId, buyerId, expectedVersion, finalPrice, now)
            .also { if (it != null) evictAll(auctionId) }

    private fun evictAll(auctionId: Uuid) {
        cache.evict(auctionId)
        cache.evictLists()
    }
}
