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
@Service
class AuctionQueryService(
    private val auctionService: AuctionService,
    private val vickreyAuctionService: VickreyAuctionService,
    private val dutchAuctionService: DutchAuctionService,
) {
    @Transactional(readOnly = true)
    fun list(type: AuctionType?, status: AuctionStatus?, page: Int, size: Int): AuctionPage =
        auctionService.getAuctions(type, status, page, size)

    @Transactional(readOnly = true)
    fun listAfter(type: AuctionType?, status: AuctionStatus?, after: AuctionCursor?, size: Int): List<Auction> =
        auctionService.getAuctionsAfter(type, status, after, size)

    @Transactional(readOnly = true)
    fun detail(auctionId: Uuid): Pair<Auction, Long?> {
        val auction = auctionService.getAuction(auctionId)
        val commitments = if (auction is VickreyAuction) vickreyAuctionService.getCommitmentCount(auctionId) else null
        return auction to commitments
    }

    /** Primary on purpose (A10): never price a purchase from a lagging replica. */
    @Transactional
    fun dutchPrice(auctionId: Uuid): DutchPriceQuote = dutchAuctionService.getPriceQuote(auctionId)
}
