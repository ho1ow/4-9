package example.kronyka.infrastructure.cache

import example.kronyka.infrastructure.resilience.ResilientCall
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlin.uuid.Uuid

/**
 * Invalidates the gateway's cached `GET /api/auctions/{id}/price` right after a sale or cancel
 * (called by the outbox relay). Stock nginx has no purge, so this sends the request with
 * `X-Cache-Refresh: 1`; the gateway bypasses the cached entry and stores the fresh response.
 * The gateway honours the header only from inside the compose network.
 * Disabled when `kronyka.gateway.internal-url` is blank (tests, single-instance runs).
 */
@Component
class GatewayPriceCacheRefresher(
    @Value("\${kronyka.gateway.internal-url:}") private val gatewayUrl: String,
    private val resilientCall: ResilientCall,
) {
    private val logger = LoggerFactory.getLogger(GatewayPriceCacheRefresher::class.java)
    private val client: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(500)).build()

    val enabled: Boolean get() = gatewayUrl.isNotBlank()

    fun refresh(auctionId: Uuid) {
        if (!enabled) return
        resilientCall.call("gateway-price-refresh", fallback = { Unit }) {
            val request = HttpRequest.newBuilder(URI.create("${gatewayUrl.trimEnd('/')}/api/auctions/$auctionId/price"))
                .timeout(Duration.ofMillis(1000))
                .header("X-Cache-Refresh", "1")
                .GET()
                .build()
            val status = client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode()
            if (status >= 500) logger.warn("Gateway price refresh for {} returned {}", auctionId, status)
            Unit
        }
    }
}
