package example.kronyka.application.auction

import example.kronyka.domain.model.AuctionStatus
import example.kronyka.domain.model.DutchPriceQuote
import example.kronyka.domain.service.DutchAuctionService
import example.kronyka.infrastructure.observability.MetricNames
import io.micrometer.core.instrument.Gauge
import io.micrometer.core.instrument.MeterRegistry
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Value
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.function.Supplier
import kotlin.time.Clock
import kotlin.uuid.Uuid

/**
 * A8: push the Dutch price instead of polling it. One ticker per instance checks, once per second,
 * every auction that has subscribers (a cached read, no DB in steady state) and sends an event only
 * when the price or the status changes. SOLD / CANCELLED / EXPIRED end the stream with `closed`.
 * The SOLD status reaches every instance within ~200 ms through the outbox -> Redis eviction.
 */
@Service
class DutchPriceStreams(
    private val dutchAuctionService: DutchAuctionService,
    meterRegistry: ObjectProvider<MeterRegistry>,
    @Value("\${kronyka.sse.max-connections:10000}") private val maxConnections: Int,
    @Value("\${kronyka.sse.timeout-ms:1800000}") private val timeoutMs: Long,
) {
    private val logger = LoggerFactory.getLogger(DutchPriceStreams::class.java)
    private val streams = ConcurrentHashMap<Uuid, CopyOnWriteArrayList<SseEmitter>>()
    private val lastSent = ConcurrentHashMap<Uuid, DutchPriceQuote>()
    private val connections = AtomicInteger()

    init {
        meterRegistry.ifAvailable?.let {
            Gauge.builder(MetricNames.SSE_CONNECTIONS, Supplier<Number> { connections.get() }).register(it)
        }
    }

    /** Throws AuctionNotFound / not-Dutch before opening the stream, so the client gets a proper 4xx. */
    fun subscribe(auctionId: Uuid): SseEmitter {
        val quote = dutchAuctionService.getPriceQuote(auctionId)
        if (connections.get() >= maxConnections) throw StreamCapacityExceededException()
        val emitter = SseEmitter(timeoutMs)
        val list = streams.computeIfAbsent(auctionId) { CopyOnWriteArrayList() }
        list += emitter
        connections.incrementAndGet()
        val remove = Runnable {
            if (list.remove(emitter)) connections.decrementAndGet()
            if (list.isEmpty()) { streams.remove(auctionId, list); lastSent.remove(auctionId) }
        }
        emitter.onCompletion(remove)
        emitter.onTimeout(remove)
        emitter.onError { remove.run() }
        send(emitter, quote)                                  // current state immediately
        if (quote.status != AuctionStatus.ACTIVE) emitter.complete()
        return emitter
    }

    @Scheduled(fixedDelayString = "\${kronyka.sse.tick-ms:1000}")
    fun tick() {
        val now = Clock.System.now()
        for ((auctionId, emitters) in streams) {
            if (emitters.isEmpty()) continue
            val quote = runCatching { dutchAuctionService.getPriceQuote(auctionId, now) }.getOrNull() ?: continue
            val previous = lastSent[auctionId]
            if (previous != null && previous.price == quote.price && previous.status == quote.status) continue
            lastSent[auctionId] = quote
            emitters.forEach { send(it, quote) }
            if (quote.status != AuctionStatus.ACTIVE) emitters.forEach { runCatching { it.complete() } }
        }
    }

    /** Comment line every 15 s keeps idle connections open through proxies. */
    @Scheduled(fixedDelayString = "\${kronyka.sse.heartbeat-ms:15000}")
    fun heartbeat() {
        streams.values.flatten().forEach { emitter ->
            runCatching { emitter.send(SseEmitter.event().comment("keep-alive")) }.onFailure { emitter.completeWithError(it) }
        }
    }

    private fun send(emitter: SseEmitter, quote: DutchPriceQuote) {
        val name = if (quote.status == AuctionStatus.ACTIVE) "price" else "closed"
        val data = buildString {
            append("{\"auction_id\":\"").append(quote.auctionId).append("\",\"current_price\":").append(quote.price)
            append(",\"status\":\"").append(quote.status.name).append('"')
            quote.nextChangeAt?.let { append(",\"next_change_at\":\"").append(it).append('"') }
            append('}')
        }
        runCatching { emitter.send(SseEmitter.event().name(name).data(data)) }
            .onFailure { logger.debug("SSE send failed: {}", it.message); emitter.completeWithError(it) }
    }
}

class StreamCapacityExceededException : RuntimeException("Too many open price streams")
