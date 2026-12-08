package example.kronyka.presentation.controller

import example.kronyka.application.auction.AuctionCommandService
import example.kronyka.application.auction.AuctionQueryService
import example.kronyka.domain.model.AuctionCursor
import example.kronyka.domain.model.AuctionStatus
import example.kronyka.domain.model.AuctionType
import example.kronyka.domain.model.VickreyAuction
import example.kronyka.domain.service.AuctionService
import example.kronyka.domain.service.DutchAuctionService
import example.kronyka.domain.service.VickreyAuctionService
import example.kronyka.presentation.dto.*
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.RestController
import kotlin.uuid.Uuid
import org.springframework.beans.factory.annotation.Value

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
        // A4: nếu client gửi cursor thì dùng keyset pagination, không dùng page offset
        if (keysetEnabled && cursor != null) {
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

    override fun getDutchPrice(id: Uuid): ApiResponse<DutchPriceResponse> {
        val price = queries.dutchPrice(id)

        return ApiResponse.success(
            DutchPriceResponse(
                auctionId = id,
                currentPrice = price
            )
        )
    }

    override fun buyDutchAuction(
        id: Uuid,
        buyerId: Uuid,
        maxPrice: Long?,
    ): ApiResponse<DutchBuyResponse> {
        val auction = commands.buyDutch(
            auctionId = id,
            buyerId = buyerId,
            maxPrice = maxPrice,
        )

        return ApiResponse.success(auction.toDutchBuyResponse())
    }
}
