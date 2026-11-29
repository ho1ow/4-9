package example.kronyka.application.auction

import example.kronyka.domain.event.AuctionSold
import example.kronyka.domain.port.DutchPurchaseOutcome
import example.kronyka.domain.port.DutchPurchaseProcessor
import example.kronyka.domain.port.DutchPurchaseRequest
import example.kronyka.domain.repository.OutboxRepository
import example.kronyka.domain.service.DutchAuctionService
import org.springframework.beans.factory.ObjectProvider
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import kotlin.time.Clock

/**
 * The single place where a Dutch purchase hits the database (A9): one transaction with the
 * conditional `UPDATE ... RETURNING` and the outbox event. Used by the direct path, the gate path
 * and the queue consumer.
 */
@Service
class DefaultDutchPurchaseProcessor(
    private val dutchAuctionService: DutchAuctionService,
    private val outbox: ObjectProvider<OutboxRepository>,
    transactionManager: ObjectProvider<PlatformTransactionManager>,
) : DutchPurchaseProcessor {
    private val tx: TransactionTemplate? = transactionManager.ifAvailable?.let(::TransactionTemplate)

    override fun process(request: DutchPurchaseRequest): DutchPurchaseOutcome = try {
        val purchase = {
            val sold = dutchAuctionService.buyNow(
                auctionId = request.auctionId, buyerId = request.buyerId, maxPrice = request.maxPrice
            )
            val price = sold.finalPrice ?: 0
            outbox.ifAvailable?.append(AuctionSold(sold.id, request.buyerId, price, Clock.System.now()))
            DutchPurchaseOutcome.Sold(sold.id, request.buyerId, price)
        }
        tx?.execute { purchase() } ?: purchase()
    } catch (ex: Exception) {
        DutchPurchaseOutcome.of(ex)
    }
}
