package example.kronyka.infrastructure.persistence.tables

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.datetime.CurrentTimestamp
import org.jetbrains.exposed.v1.datetime.timestamp

/** Transactional outbox. Owner: A (task A7). */
object OutboxTable : Table("outbox") {
    val id = uuid("id")
    val auctionId = uuid("auction_id")
    val eventType = varchar("event_type", 40)
    val payload = text("payload")
    val createdAt = timestamp("created_at").defaultExpression(CurrentTimestamp)
    val publishedAt = timestamp("published_at").nullable()

    init {
        index("idx_outbox_pending", false, publishedAt, createdAt)
    }

    override val primaryKey = PrimaryKey(id)
}
