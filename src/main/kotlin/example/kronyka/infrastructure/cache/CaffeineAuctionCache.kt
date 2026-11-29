package example.kronyka.infrastructure.cache

import com.github.benmanes.caffeine.cache.Caffeine
import example.kronyka.domain.model.Auction
import example.kronyka.domain.model.AuctionPage
import example.kronyka.infrastructure.observability.MetricNames
import io.micrometer.core.instrument.MeterRegistry
import java.time.Duration
import kotlin.uuid.Uuid

/**
 * A6: per-instance cache.
 * - Detail: TTL [detailTtl] (upper bound for staleness if a cross-instance eviction is lost).
 * - List pages: TTL [listTtl] (1 s): absorbs the hot first pages, including their COUNT(*).
 */
class CaffeineAuctionCache(
    detailTtl: Duration,
    listTtl: Duration,
    private val meterRegistry: MeterRegistry?,
) : AuctionCache {
    private val details = Caffeine.newBuilder().maximumSize(100_000).expireAfterWrite(detailTtl).build<Uuid, Auction>()
    private val pages = Caffeine.newBuilder().maximumSize(10_000).expireAfterWrite(listTtl).build<String, AuctionPage>()

    override fun get(id: Uuid): Auction? = details.getIfPresent(id).also { record("detail", it != null) }
    override fun put(auction: Auction) = details.put(auction.id, auction)
    override fun evict(id: Uuid) = details.invalidate(id)
    override fun getPage(key: String): AuctionPage? = pages.getIfPresent(key).also { record("list", it != null) }
    override fun putPage(key: String, page: AuctionPage) = pages.put(key, page)
    override fun evictLists() = pages.invalidateAll()

    private fun record(kind: String, hit: Boolean) {
        meterRegistry?.counter(if (hit) MetricNames.CACHE_HIT else MetricNames.CACHE_MISS, "cache", kind)?.increment()
    }
}
