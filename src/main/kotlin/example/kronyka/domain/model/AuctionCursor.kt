package example.kronyka.domain.model

import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Keyset pagination position (A4): the last item of the previous page in
 * `ORDER BY created_at DESC, id DESC` order.
 */
data class AuctionCursor(val createdAt: Instant, val id: Uuid) {
    fun encode(): String = "${createdAt.toEpochMilliseconds()}_$id"

    companion object {
        fun decode(value: String): AuctionCursor {
            val (millis, id) = value.split("_", limit = 2).also {
                require(it.size == 2) { "Invalid cursor" }
            }
            return AuctionCursor(
                createdAt = Instant.fromEpochMilliseconds(millis.toLongOrNull() ?: throw IllegalArgumentException("Invalid cursor")),
                id = runCatching { Uuid.parse(id) }.getOrElse { throw IllegalArgumentException("Invalid cursor") },
            )
        }
    }
}
