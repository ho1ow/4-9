package example.kronyka.presentation.controller

import example.kronyka.application.auction.DutchPriceStreams
import io.swagger.v3.oas.annotations.Operation
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import kotlin.uuid.Uuid

/** A8: Server-Sent Events for the Dutch price (replaces polling GET /price). */
@RestController
@RequestMapping("/api")
class PriceStreamController(private val streams: DutchPriceStreams) {

    @Operation(
        summary = "[Dutch Engine] Stream price changes (Server-Sent Events)",
        description = "Events: `price` when the price or status changes, `closed` when the auction is SOLD, CANCELLED or EXPIRED."
    )
    @GetMapping("/auctions/{id}/price/stream", produces = [MediaType.TEXT_EVENT_STREAM_VALUE])
    fun stream(@PathVariable id: Uuid): SseEmitter = streams.subscribe(id)
}
