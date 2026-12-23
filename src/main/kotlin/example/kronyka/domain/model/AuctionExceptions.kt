package example.kronyka.domain.model

sealed class AuctionException(message: String? = null) : RuntimeException(message)

class AuctionCancellationException : AuctionException()

class AuctionNotFoundException : AuctionException()

class BidNotFoundException : AuctionException()

class InvalidAuctionStateException(message: String) : AuctionException(message)

class InvalidAuctionTypeException : AuctionException()

class InvalidDepositException : AuctionException()

class RevealMismatchException(message: String? = null) : AuctionException(message)

class UnauthorizedAuctionActionException : AuctionException()

class InvalidReservePriceException : AuctionException()

class InvalidAuctionTimeException : AuctionException()

class DutchPurchaseConflictException(
    message: String = "Dutch auction has already been purchased or modified"
) : AuctionException(message)

/** A9: current price is above the buyer's max_price (price changed since they looked). */
class DutchPriceChangedException(message: String) : AuctionException(message)

/**
 * Internal: another first commitment of the same bidder created the bid row after this one read it.
 * The transaction is rolled back and the commitment retried once as a re-commitment.
 */
class ConcurrentFirstCommitmentException : AuctionException("Concurrent commitment, retry")
