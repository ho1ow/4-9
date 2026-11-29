package example.kronyka.infrastructure.config

import jakarta.servlet.http.HttpServletRequest
import org.springframework.stereotype.Component
import org.springframework.web.filter.ShallowEtagHeaderFilter

/**
 * ETag + 304 for GET /api/auctions/{id}/price only. Browsers revalidate (Cache-Control: no-cache) and
 * get a body-less 304 while the price is unchanged. Restricted to that path on purpose: the shallow
 * ETag filter buffers the whole response, which would break the SSE stream (/price/stream).
 */
@Component
class PriceEtagFilter : ShallowEtagHeaderFilter() {
    override fun shouldNotFilter(request: HttpServletRequest): Boolean =
        !PRICE_PATH.matches(request.requestURI)

    private companion object {
        val PRICE_PATH = Regex("^/api/auctions/[^/]+/price$")
    }
}
