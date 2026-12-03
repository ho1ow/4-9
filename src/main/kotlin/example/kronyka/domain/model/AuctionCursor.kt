package example.kronyka.domain.model

import kotlin.time.Instant
import kotlin.uuid.Uuid

// A4: class AuctionCursor để hỗ trợ phân trang theo createdAt và id
// nó lưu mốc cho biết trang tiếp theo bắt đầu từ auction nào 
// encode để server gửi cho client, rồi client gửi lại cho server để lấy trang tiếp theo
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