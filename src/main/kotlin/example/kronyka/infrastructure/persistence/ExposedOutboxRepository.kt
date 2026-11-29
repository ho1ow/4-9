package example.kronyka.infrastructure.persistence

import example.kronyka.domain.event.AuctionCancelled
import example.kronyka.domain.event.AuctionEvent
import example.kronyka.domain.event.AuctionSettled
import example.kronyka.domain.event.AuctionSold
import example.kronyka.domain.event.OutboxMessage
import example.kronyka.domain.repository.OutboxRepository
import example.kronyka.infrastructure.config.FeatureFlagKeys
import example.kronyka.infrastructure.persistence.tables.OutboxTable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.vendors.ForUpdateOption
import org.jetbrains.exposed.v1.core.vendors.PostgreSQLDialect
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.jdbc.update
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * A7: transactional outbox on PostgreSQL. [append] joins the caller's transaction, so the event
 * is stored if and only if the state change commits.
 */
@OptIn(kotlin.uuid.ExperimentalUuidApi::class)
@Repository
@ConditionalOnProperty(name = [FeatureFlagKeys.OUTBOX], havingValue = "true")
class ExposedOutboxRepository : OutboxRepository {

    @Transactional
    override fun append(event: AuctionEvent) {
        OutboxTable.insert {
            it[id] = Uuid.generateV7()
            it[auctionId] = event.auctionId
            it[eventType] = event.type()
            it[payload] = encode(event).toString()
            it[createdAt] = event.occurredAt
        }
    }

    /** Must run inside a transaction; rows locked here are skipped by other relays. */
    @Transactional
    override fun fetchPending(limit: Int): List<OutboxMessage> {
        val postgres = TransactionManager.current().db.dialect is PostgreSQLDialect
        return OutboxTable.selectAll().where { OutboxTable.publishedAt.isNull() }
            .orderBy(OutboxTable.createdAt, SortOrder.ASC)
            .limit(limit)
            .forUpdate(
                if (postgres) ForUpdateOption.PostgreSQL.ForUpdate(ForUpdateOption.PostgreSQL.MODE.SKIP_LOCKED)
                else ForUpdateOption.ForUpdate
            )
            .map { row ->
                OutboxMessage(
                    id = row[OutboxTable.id],
                    event = decode(row[OutboxTable.eventType], row[OutboxTable.auctionId], row[OutboxTable.payload]),
                    createdAt = row[OutboxTable.createdAt],
                )
            }
    }

    @Transactional
    override fun markPublished(ids: List<Uuid>) {
        if (ids.isEmpty()) return
        OutboxTable.update({ OutboxTable.id inList ids }) { it[publishedAt] = Clock.System.now() }
    }

    @Transactional(readOnly = false)
    override fun countPending(): Long = OutboxTable.selectAll().where { OutboxTable.publishedAt.isNull() }.count()

    @Transactional
    override fun deletePublishedBefore(before: Instant): Int =
        OutboxTable.deleteWhere { OutboxTable.publishedAt lessEq before }

    private fun AuctionEvent.type(): String = when (this) {
        is AuctionSold -> "AuctionSold"
        is AuctionCancelled -> "AuctionCancelled"
        is AuctionSettled -> "AuctionSettled"
    }

    private fun encode(event: AuctionEvent): JsonObject = buildJsonObject {
        put("occurred_at", event.occurredAt.toEpochMilliseconds())
        when (event) {
            is AuctionSold -> { put("buyer_id", event.buyerId.toString()); put("final_price", event.finalPrice) }
            is AuctionCancelled -> Unit
            is AuctionSettled -> { event.winnerId?.let { put("winner_id", it.toString()) }; event.finalPrice?.let { put("final_price", it) } }
        }
    }

    private fun decode(type: String, auctionId: Uuid, payload: String): AuctionEvent {
        val json = Json.parseToJsonElement(payload).jsonObject
        val at = Instant.fromEpochMilliseconds(json["occurred_at"]?.jsonPrimitive?.longOrNull ?: 0)
        return when (type) {
            "AuctionSold" -> AuctionSold(
                auctionId, Uuid.parse(json.getValue("buyer_id").jsonPrimitive.content),
                json["final_price"]?.jsonPrimitive?.longOrNull ?: 0, at
            )
            "AuctionSettled" -> AuctionSettled(
                auctionId, json["winner_id"]?.jsonPrimitive?.content?.let(Uuid::parse),
                json["final_price"]?.jsonPrimitive?.longOrNull, at
            )
            else -> AuctionCancelled(auctionId, at)
        }
    }
}
