package example.kronyka.infrastructure.redis

import example.kronyka.domain.port.DutchPurchaseGate
import kotlin.uuid.Uuid

/**
 * Redis implementation of [DutchPurchaseGate]. Owner: C (task C5).
 *
 * Plan:
 * - `SET kronyka:dutch:{id}:sold <buyerId> NX EX 3600` -> OK = proceed, nil = reject (409).
 * - Keep an in-memory "sold" set per instance so later requests skip Redis entirely.
 * - Wrap Redis calls in `ResilientCall` (C6); on Redis failure fall back to `true` (DB decides).
 *
 * Requires `spring-boot-starter-data-redis` (C adds it to build.gradle.kts). Not wired yet.
 */
class RedisDutchPurchaseGate : DutchPurchaseGate {
    override fun tryAcquire(auctionId: Uuid, buyerId: Uuid): Boolean =
        TODO("C5: SET ${RedisKeys.dutchSold(auctionId)} buyerId NX EX 3600")

    override fun release(auctionId: Uuid): Unit =
        TODO("C5: DEL ${RedisKeys.dutchSold(auctionId)}")
}
