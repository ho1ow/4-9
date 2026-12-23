package example.kronyka.application.auction

import example.kronyka.domain.model.Auction
import example.kronyka.domain.model.AuctionCursor
import example.kronyka.domain.model.AuctionPage
import example.kronyka.domain.model.AuctionStatus
import example.kronyka.domain.model.AuctionType
import example.kronyka.domain.model.DutchPriceQuote
import example.kronyka.domain.model.VickreyAuction
import example.kronyka.domain.service.AuctionService
import example.kronyka.domain.service.DutchAuctionService
import example.kronyka.domain.service.VickreyAuctionService
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import kotlin.uuid.Uuid

/**
 * Read use cases (A5/A10).
 *
 * Routing rule with `kronyka.feature.read-replica.enabled=true`:
 * - `readOnly = true`  -> replica: list and detail (bounded staleness is acceptable).
 * - default (primary): Dutch price, because buyers act on it; and every write path.
 */
/**
 * List and detail open no transaction here: each repository call takes its own short read-only
 * transaction, so a connection is held only while a query runs (cache hits need none). Measured:
 * a use-case-wide transaction exhausted the pool at 1000 detail req/s (183-249 waiting, p95 0.24-1 s).
 */
@Service
class AuctionQueryService(
    private val auctionService: AuctionService,
    private val vickreyAuctionService: VickreyAuctionService,
    private val dutchAuctionService: DutchAuctionService,
) {
    fun list(type: AuctionType?, status: AuctionStatus?, page: Int, size: Int): AuctionPage =
        auctionService.getAuctions(type, status, page, size)

    fun listAfter(type: AuctionType?, status: AuctionStatus?, after: AuctionCursor?, size: Int): List<Auction> =
        auctionService.getAuctionsAfter(type, status, after, size)

    fun detail(auctionId: Uuid): Pair<Auction, Long?> {
        val auction = auctionService.getAuction(auctionId)
        val commitments = if (auction is VickreyAuction) vickreyAuctionService.getCommitmentCount(auctionId) else null
        return auction to commitments
    }

    /** Primary on purpose (A10): never price a purchase from a lagging replica. */
    @Transactional
    fun dutchPrice(auctionId: Uuid): DutchPriceQuote = dutchAuctionService.getPriceQuote(auctionId)
}
