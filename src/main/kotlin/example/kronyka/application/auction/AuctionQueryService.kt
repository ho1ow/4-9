package example.kronyka.application.auction

import example.kronyka.domain.model.Auction
import example.kronyka.domain.model.AuctionCursor
import example.kronyka.domain.model.AuctionPage
import example.kronyka.domain.model.AuctionStatus
import example.kronyka.domain.model.AuctionType
import example.kronyka.domain.model.VickreyAuction
import example.kronyka.domain.service.AuctionService
import example.kronyka.domain.service.DutchAuctionService
import example.kronyka.domain.service.VickreyAuctionService
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid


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

    @Transactional(readOnly = true)
    fun dutchPrice(auctionId: Uuid): Long = dutchAuctionService.getCurrentPrice(auctionId)
}