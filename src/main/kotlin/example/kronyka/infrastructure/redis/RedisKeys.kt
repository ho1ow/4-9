package example.kronyka.infrastructure.redis

import kotlin.uuid.Uuid

/**
 * Single source of truth for Redis key names. Owner: C. Used by A (cache) and B (rate limit, if done in-app).
 */
object RedisKeys {
    private const val PREFIX = "kronyka"

    fun auction(id: Uuid) = "$PREFIX:auction:$id"
    fun auctionList(queryHash: String) = "$PREFIX:list:$queryHash"
    fun dutchSold(id: Uuid) = "$PREFIX:dutch:$id:sold"
    fun rateLimit(clientIp: String) = "$PREFIX:rl:$clientIp"

    /** Pub/sub channel for auction events (outbox relay -> SSE, A8). */
    const val EVENTS_CHANNEL = "$PREFIX:events"
}
