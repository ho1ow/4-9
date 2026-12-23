package example.kronyka.infrastructure.redis

import com.github.benmanes.caffeine.cache.Caffeine
import example.kronyka.domain.port.DutchPurchaseOutcome
import example.kronyka.domain.port.DutchPurchaseOutcome.Failed
import example.kronyka.domain.port.DutchPurchaseOutcome.Kind
import example.kronyka.domain.port.DutchPurchaseOutcome.Sold
import example.kronyka.domain.port.DutchPurchaseProcessor
import example.kronyka.domain.port.DutchPurchaseQueue
import example.kronyka.domain.port.DutchPurchaseRequest
import example.kronyka.infrastructure.config.FeatureFlagKeys
import example.kronyka.infrastructure.resilience.ResilientCall
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.DisposableBean
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.data.redis.connection.MessageListener
import org.springframework.data.redis.connection.RedisConnectionFactory
import org.springframework.data.redis.connection.RedisStreamCommands
import org.springframework.data.redis.connection.stream.Consumer
import org.springframework.data.redis.connection.stream.MapRecord
import org.springframework.data.redis.connection.stream.ReadOffset
import org.springframework.data.redis.connection.stream.StreamOffset
import org.springframework.data.redis.connection.stream.StreamRecords
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.listener.ChannelTopic
import org.springframework.data.redis.listener.RedisMessageListenerContainer
import org.springframework.data.redis.stream.StreamMessageListenerContainer
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.uuid.Uuid

/**
 * C5 option 2 (toggle `dutch-queue`): Queue-based load leveling with Redis Streams.
 *
 * - [submit]: append the request to the stream, then wait for the reply.
 * - Consumer: one consumer per instance in group `dutch-buyers`; records are processed one by one,
 *   so the database sees at most one purchase per instance at a time. Sold auctions are remembered
 *   locally and answered without touching the database.
 * - Reply: published on `kronyka:dutch:replies`; the instance holding the request completes it.
 * - Redis failure on submit uses the direct purchase path. After a timeout the
 *   request may still be processed, so the client should check the auction.
 */
class RedisDutchPurchaseQueue(
    private val redis: StringRedisTemplate,
    private val connectionFactory: RedisConnectionFactory,
    private val processor: DutchPurchaseProcessor,
    private val resilientCall: ResilientCall,
    private val replyTimeout: Duration,
) : DutchPurchaseQueue, DisposableBean {
    private val logger = LoggerFactory.getLogger(RedisDutchPurchaseQueue::class.java)
    private val instanceId = UUID.randomUUID().toString()
    private val pending = ConcurrentHashMap<String, CompletableFuture<DutchPurchaseOutcome>>()
    private val sold = Caffeine.newBuilder().maximumSize(100_000).expireAfterWrite(Duration.ofHours(1)).build<Uuid, Boolean>()
    private val streamContainer: StreamMessageListenerContainer<String, MapRecord<String, String, String>>
    private val replyContainer = RedisMessageListenerContainer()

    init {
        resilientCall.call("redis-dutch-queue-init", fallback = { Unit }) {
            try {
                redis.opsForStream<String, String>().createGroup(STREAM, ReadOffset.from("0"), GROUP)
            } catch (ex: Exception) {
                // A pre-existing group is expected during app restart; other Redis failures
                // must escape this block so ResilientCall can record them and fall back.
                val isExistingGroup = generateSequence<Throwable>(ex) { it.cause }
                    .any { it.message.orEmpty().contains("BUSYGROUP") }
                if (!isExistingGroup) throw ex
            }
            Unit
        }
        streamContainer = StreamMessageListenerContainer.create(
            connectionFactory,
            StreamMessageListenerContainer.StreamMessageListenerContainerOptions.builder()
                .pollTimeout(Duration.ofMillis(100))
                .batchSize(100)
                .errorHandler {
                    logger.warn("Dutch queue consumer error: {}", it.message)
                    resilientCall.call("redis-dutch-queue-consumer", fallback = { Unit }) { throw it }
                }
                .build()
        )
        streamContainer.receiveAutoAck(
            Consumer.from(GROUP, instanceId),
            StreamOffset.create(STREAM, ReadOffset.lastConsumed()),
        ) { record -> consume(record.value) }
        streamContainer.start()

        replyContainer.setConnectionFactory(connectionFactory)
        replyContainer.addMessageListener(MessageListener { message, _ -> onReply(String(message.body)) }, ChannelTopic(REPLIES))
        replyContainer.afterPropertiesSet()
        replyContainer.start()
    }

    override fun submit(request: DutchPurchaseRequest): DutchPurchaseOutcome {
        if (sold.getIfPresent(request.auctionId) == true) {
            return Failed(Kind.CONFLICT, "Dutch auction has already been sold")
        }
        val requestId = UUID.randomUUID().toString()
        val future = CompletableFuture<DutchPurchaseOutcome>()
        pending[requestId] = future
        try {
            val queued = resilientCall.call("redis-dutch-queue", fallback = { false }) {
                redis.opsForStream<String, String>().add(
                    StreamRecords.newRecord().ofMap(
                        mapOf(
                            "req" to requestId,
                            "auction" to request.auctionId.toString(),
                            "buyer" to request.buyerId.toString(),
                            "max" to (request.maxPrice?.toString() ?: ""),
                        )
                    ).withStreamKey(STREAM),
                    // Bounded stream: Redis runs with noeviction, so trim old (processed) records.
                    RedisStreamCommands.XAddOptions.maxlen(MAX_STREAM_LENGTH).approximateTrimming(true),
                )
                true
            }
            if (!queued) return processor.process(request)          // Redis down: Phase 1 path
            return future.get(replyTimeout.toMillis(), TimeUnit.MILLISECONDS)
        } catch (ex: TimeoutException) {
            return Failed(Kind.ERROR, "Purchase is still being processed, check the auction status")
        } finally {
            pending.remove(requestId)
        }
    }

    /** Consumer side: runs on the container's polling thread, one record at a time. */
    private fun consume(fields: Map<String, String>) {
        val requestId = fields["req"] ?: return
        val auctionId = runCatching { Uuid.parse(fields.getValue("auction")) }.getOrNull() ?: return
        val outcome = processPurchase(auctionId, fields)
        if (outcome is Sold) sold.put(auctionId, true)
        if (pending[requestId]?.complete(outcome) == true) return
        publishReply(requestId, outcome)
    }

    private fun processPurchase(auctionId: Uuid, fields: Map<String, String>): DutchPurchaseOutcome {
        if (sold.getIfPresent(auctionId) == true) {
            return Failed(Kind.CONFLICT, "Dutch auction has already been sold")
        }
        return processor.process(
            DutchPurchaseRequest(
                auctionId = auctionId,
                buyerId = Uuid.parse(fields.getValue("buyer")),
                maxPrice = fields["max"]?.takeIf { it.isNotEmpty() }?.toLong(),
            )
        )
    }

    private fun publishReply(requestId: String, outcome: DutchPurchaseOutcome) {
        val reply = encodeReply(requestId, outcome)
        resilientCall.call("redis-dutch-queue-reply", fallback = { Unit }) {
            redis.convertAndSend(REPLIES, reply)
            Unit
        }
    }

    private fun encodeReply(requestId: String, outcome: DutchPurchaseOutcome): String = when (outcome) {
        is Sold -> "$requestId|SOLD|${outcome.auctionId}|${outcome.winnerId}|${outcome.finalPrice}"
        is Failed -> "$requestId|FAILED|${outcome.kind}|${outcome.message.replace('|', '/')}"
    }

    private fun onReply(body: String) {
        val parts = body.split('|')
        val future = pending[parts[0]] ?: return
        val outcome = decodeReply(parts)
        if (outcome is Sold) sold.put(outcome.auctionId, true)
        future.complete(outcome)
    }

    private fun decodeReply(parts: List<String>): DutchPurchaseOutcome = when (parts.getOrNull(1)) {
        "SOLD" -> Sold(Uuid.parse(parts[2]), Uuid.parse(parts[3]), parts[4].toLong())
        else -> Failed(runCatching { Kind.valueOf(parts[2]) }.getOrDefault(Kind.ERROR), parts.getOrElse(3) { "" })
    }

    override fun destroy() {
        runCatching { streamContainer.stop() }
        runCatching { replyContainer.stop() }
    }

    companion object {
        const val STREAM = "kronyka:dutch:queue"
        const val GROUP = "dutch-buyers"
        const val REPLIES = "kronyka:dutch:replies"
        const val MAX_STREAM_LENGTH = 100_000L
    }
}

@Configuration
class DutchQueueConfig {
    @Bean
    @ConditionalOnProperty(name = [FeatureFlagKeys.DUTCH_QUEUE], havingValue = "true")
    fun redisDutchPurchaseQueue(
        redis: StringRedisTemplate,
        connectionFactory: RedisConnectionFactory,
        processor: DutchPurchaseProcessor,
        resilientCall: ResilientCall,
        @Value("\${kronyka.dutch-queue.reply-timeout-ms:5000}") replyTimeoutMs: Long,
    ): DutchPurchaseQueue =
        RedisDutchPurchaseQueue(redis, connectionFactory, processor, resilientCall, Duration.ofMillis(replyTimeoutMs))
}
