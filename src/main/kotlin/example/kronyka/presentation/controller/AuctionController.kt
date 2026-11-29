package example.kronyka.presentation.controller

import example.kronyka.application.auction.AuctionCommandService
import example.kronyka.application.auction.AuctionQueryService
import example.kronyka.domain.model.AuctionCursor
import example.kronyka.domain.model.AuctionStatus
import example.kronyka.domain.model.AuctionType
import example.kronyka.presentation.dto.*
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.CacheControl
import org.springframework.http.ResponseEntity
import kotlin.time.Clock
import org.springframework.web.bind.annotation.RestController
import kotlin.uuid.Uuid

/**
 * Thin HTTP adapter. Transactions live in the application layer (A5):
 * [AuctionCommandService] for writes, [AuctionQueryService] for reads.
 */
@RestController
class AuctionController(
    private val commands: AuctionCommandService,
    private val queries: AuctionQueryService,
    @Value("\${kronyka.feature.keyset.enabled:false}") private val keysetEnabled: Boolean,
) : AuctionApi {

    override fun getAuctions(
        type: AuctionType?,
        status: AuctionStatus?,
        page: Int,
        size: Int,
        cursor: String?,
    ): ApiResponse<AuctionPageResponse> {
        if (keysetEnabled && cursor != null) {
            // A4: keyset page, no OFFSET and no COUNT(*).
            val items = queries.listAfter(type, status, AuctionCursor.decode(cursor), size)
            return ApiResponse.success(
                AuctionPageResponse(
                    total = null,
                    items = items.map { it.toDetailResponse() },
                    nextCursor = items.takeIf { it.size == size }?.last()?.let { AuctionCursor(it.createdAt, it.id).encode() },
                )
            )
        }
        val auctions = queries.list(type, status, page, size)
        return ApiResponse.success(
            AuctionPageResponse(
                total = auctions.total,
                items = auctions.items.map { it.toDetailResponse() },
                nextCursor = if (keysetEnabled && auctions.items.size == size) {
                    auctions.items.last().let { AuctionCursor(it.createdAt, it.id).encode() }
                } else null,
            )
        )
    }

    override fun createVickreyAuction(
        sellerId: Uuid,
        request: CreateVickreyAuctionRequest
    ): ApiResponse<CreateAuctionResponse> {
        val vickreyAuction = commands.createVickreyAuction(
            sellerId = sellerId,
            title = request.title!!,
            startTime = request.startTime!!,
            reservePrice = request.reservePrice!!,
            commitEndTime = request.commitEndTime!!,
            revealEndTime = request.revealEndTime!!,
        )
        return ApiResponse.success(vickreyAuction.toCreateResponse())
    }

    override fun getAuction(id: Uuid): ApiResponse<AuctionDetailResponse> {
        val (auction, totalCommitments) = queries.detail(id)
        return ApiResponse.success(auction.toDetailResponse(totalCommitments))
    }

    override fun cancelAuction(
        id: Uuid,
        sellerId: Uuid
    ): ApiResponse<CancelAuctionResponse> {
        commands.cancelAuction(auctionId = id, sellerId = sellerId)
        return ApiResponse.success(CancelAuctionResponse(auctionId = id))
    }

    override fun commitBid(
        id: Uuid,
        bidderId: Uuid,
        request: CommitBidRequest
    ): ApiResponse<CommitBidResponse> {
        val bid = commands.commitBid(
            auctionId = id,
            bidderId = bidderId,
            blindHash = request.blindHash!!,
            lockupDeposit = request.lockupDeposit!!
        )
        return ApiResponse.success(bid.toCommitResponse())
    }

    override fun revealBid(
        id: Uuid,
        bidderId: Uuid,
        request: RevealBidRequest
    ): ApiResponse<RevealBidResponse> {
        val bid = commands.revealBid(
            auctionId = id,
            bidderId = bidderId,
            actualBid = request.actualBid!!,
            secretSalt = request.secretSalt!!
        )
        return ApiResponse.success(bid.toRevealResponse())
    }

    override fun createDutchAuction(
        sellerId: Uuid,
        request: CreateDutchAuctionRequest
    ): ApiResponse<CreateAuctionResponse> {
        val auction = commands.createDutchAuction(
            sellerId = sellerId,
            title = request.title!!,
            startPrice = request.startPrice!!,
            floorPrice = request.floorPrice!!,
            stepDecrement = request.stepDecrement!!,
            stepIntervalSeconds = request.stepIntervalSeconds!!,
            startTime = request.startTime!!,
            endTime = request.endTime!!
        )
        return ApiResponse.success(
            CreateAuctionResponse(
                auctionId = auction.id,
                title = auction.title,
                type = auction.type,
                sellerId = auction.sellerId,
                startTime = auction.startTime,
                endTime = auction.endTime,
                status = auction.status.name
            )
        )
    }

    /**
     * Price caching, split by audience:
     * - Gateway (nginx): `X-Accel-Expires` = seconds until the next price step (<= [PRICE_MAX_AGE_SECONDS]).
     *   nginx honours it, strips it from the client response, and is invalidated on sale/cancel
     *   (outbox relay -> X-Cache-Refresh), so it never serves a stale status for long.
     * - Browsers/CDNs: `Cache-Control: no-cache` + ETag (see PriceEtagFilter): they revalidate every
     *   time and get a body-less 304 while the price is unchanged. A browser cannot be invalidated by
     *   the server, so it must not keep its own copy (measured: browser + gateway staleness stacked).
     */
    override fun getDutchPrice(id: Uuid): ResponseEntity<ApiResponse<DutchPriceResponse>> {
        val quote = queries.dutchPrice(id)
        val now = Clock.System.now()
        val untilChange = quote.nextChangeAt?.let { (it - now).inWholeSeconds } ?: PRICE_MAX_AGE_SECONDS
        val gatewayTtl = untilChange.coerceIn(1, PRICE_MAX_AGE_SECONDS)
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noCache())
            .header("X-Accel-Expires", gatewayTtl.toString())
            .body(
                ApiResponse.success(
                    DutchPriceResponse(
                        auctionId = id, currentPrice = quote.price,
                        nextChangeAt = quote.nextChangeAt, status = quote.status.name,
                    )
                )
            )
    }

    private companion object {
        const val PRICE_MAX_AGE_SECONDS = 10L
    }

    override fun buyDutchAuction(
        id: Uuid,
        buyerId: Uuid,
        maxPrice: Long?,
    ): ApiResponse<DutchBuyResponse> =
        commands.buyDutch(auctionId = id, buyerId = buyerId, maxPrice = maxPrice).let {
            ApiResponse.success(DutchBuyResponse(auctionId = it.auctionId, winnerId = it.winnerId, finalPrice = it.finalPrice, status = "SOLD"))
        }
}
