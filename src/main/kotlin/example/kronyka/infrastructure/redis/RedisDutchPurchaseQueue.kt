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
 * - [submit]: `XADD kronyka:dutch:queue` {req, auction, buyer, max, origin}, then wait for the reply.
 * - Consumer: one consumer per instance in group `dutch-buyers`; records are processed one by one,
 *   so the database sees at most one purchase per instance at a time. Sold auctions are remembered
 *   locally and answered without touching the database.
 * - Reply: published on `kronyka:dutch:replies`; the instance holding the request completes it.
 * - Redis failure on submit -> direct purchase (Phase 1 path). Reply timeout -> 503: the request may
 *   still be processed, the client checks the auction (documented trade-off of async processing).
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
        val outcome = if (sold.getIfPresent(auctionId) == true) {
            Failed(Kind.CONFLICT, "Dutch auction has already been sold")
        } else {
            processor.process(
                DutchPurchaseRequest(
                    auctionId = auctionId,
                    buyerId = Uuid.parse(fields.getValue("buyer")),
                    maxPrice = fields["max"]?.takeIf { it.isNotEmpty() }?.toLong(),
                )
            )
        }
        if (outcome is Sold || (outcome is Failed && outcome.kind == Kind.CONFLICT)) sold.put(auctionId, true)
        val reply = when (outcome) {
            is Sold -> "$requestId|SOLD|${outcome.auctionId}|${outcome.winnerId}|${outcome.finalPrice}"
            is Failed -> "$requestId|FAILED|${outcome.kind}|${outcome.message.replace('|', '/')}"
        }
        // Local requester: complete directly; otherwise publish for the instance that holds it.
        if (!complete(reply)) {
            resilientCall.call("redis-dutch-queue-reply", fallback = { Unit }) {
                redis.convertAndSend(REPLIES, reply)
                Unit
            }
        }
    }

    private fun onReply(body: String) {
        complete(body)
    }

    private fun complete(body: String): Boolean {
        val parts = body.split('|')
        val future = pending[parts[0]] ?: return false
        val outcome = when (parts.getOrNull(1)) {
            "SOLD" -> Sold(Uuid.parse(parts[2]), Uuid.parse(parts[3]), parts[4].toLong())
            else -> Failed(runCatching { Kind.valueOf(parts[2]) }.getOrDefault(Kind.ERROR), parts.getOrElse(3) { "" })
        }
        if (outcome is Sold || (outcome is Failed && outcome.kind == Kind.CONFLICT)) {
            (outcome as? Sold)?.let { sold.put(it.auctionId, true) }
        }
        return future.complete(outcome)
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
