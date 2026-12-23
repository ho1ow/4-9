package example.kronyka.presentation.advice

import example.kronyka.domain.model.*
import example.kronyka.infrastructure.security.PasswordHashingOverloadedException
import example.kronyka.presentation.dto.ApiResponse
import example.kronyka.presentation.dto.ErrorCode
import org.slf4j.LoggerFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpHeaders
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.HttpMediaTypeNotSupportedException
import org.springframework.web.HttpRequestMethodNotSupportedException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.ServletRequestBindingException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.servlet.resource.NoResourceFoundException
import java.sql.SQLException
import java.util.UUID

/**
 * B4: every error has a stable code and a message that never echoes request content,
 * SQL, class names or stack traces (fixes V6, V20, V21, V26). Unexpected errors are logged
 * with a `traceId` that is returned to the client for support.
 */
@RestControllerAdvice
class GlobalExceptionHandler {
    private val logger = LoggerFactory.getLogger(GlobalExceptionHandler::class.java)

    @ExceptionHandler(MethodArgumentTypeMismatchException::class)
    fun handleTypeMismatch(ex: MethodArgumentTypeMismatchException): ResponseEntity<ApiResponse<Unit>> =
        respond(ErrorCode.BAD_REQUEST, "Invalid value for parameter '${ex.name}'")

    @ExceptionHandler(PasswordHashingOverloadedException::class)
    fun handleOverloaded(ex: PasswordHashingOverloadedException): ResponseEntity<ApiResponse<Unit>> =
        ResponseEntity.status(ErrorCode.SERVICE_OVERLOADED.httpStatus)
            .header(HttpHeaders.RETRY_AFTER, "1")
            .body(ApiResponse.error(ErrorCode.SERVICE_OVERLOADED, ErrorCode.SERVICE_OVERLOADED.message))

    @ExceptionHandler(example.kronyka.application.auction.StreamCapacityExceededException::class)
    fun handleStreamCapacity(ex: example.kronyka.application.auction.StreamCapacityExceededException): ResponseEntity<ApiResponse<Unit>> =
        ResponseEntity.status(ErrorCode.SERVICE_OVERLOADED.httpStatus)
            .header(HttpHeaders.RETRY_AFTER, "5")
            .body(ApiResponse.error(ErrorCode.SERVICE_OVERLOADED, "Too many open price streams, poll GET /price instead"))

    @ExceptionHandler(AppException::class)
    fun handleAppException(ex: AppException): ResponseEntity<ApiResponse<Unit>> =
        respond(ex.errorCode, ex.message ?: ex.errorCode.message)

    @ExceptionHandler(DataIntegrityViolationException::class)
    fun handleDataIntegrityViolation(ex: DataIntegrityViolationException): ResponseEntity<ApiResponse<Unit>> =
        respond(ErrorCode.DATA_INTEGRITY_VIOLATION)

    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun handleValidationException(ex: MethodArgumentNotValidException): ResponseEntity<ApiResponse<Unit>> =
        respond(
            ErrorCode.VALIDATION_FAILED,
            ex.bindingResult.fieldErrors.joinToString("; ") { "${it.field}: ${it.defaultMessage}" }
        )

    /** V20: never echo the request body back. */
    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun handleHttpMessageNotReadable(ex: HttpMessageNotReadableException): ResponseEntity<ApiResponse<Unit>> =
        respond(ErrorCode.MALFORMED_JSON)

    @ExceptionHandler(ServletRequestBindingException::class)
    fun handleServletRequestBinding(ex: ServletRequestBindingException): ResponseEntity<ApiResponse<Unit>> =
        respond(ErrorCode.BAD_REQUEST)

    @ExceptionHandler(IllegalArgumentException::class)
    fun handleIllegalArgument(ex: IllegalArgumentException): ResponseEntity<ApiResponse<Unit>> =
        respond(ErrorCode.BAD_REQUEST, ex.message ?: ErrorCode.BAD_REQUEST.message)

    /** V26: unknown paths are 404, not 500. */
    @ExceptionHandler(NoResourceFoundException::class)
    fun handleNotFound(ex: NoResourceFoundException): ResponseEntity<ApiResponse<Unit>> =
        respond(ErrorCode.RESOURCE_NOT_FOUND)

    /** V21: wrong Content-Type is 415, not 500. */
    @ExceptionHandler(HttpMediaTypeNotSupportedException::class)
    fun handleMediaType(ex: HttpMediaTypeNotSupportedException): ResponseEntity<ApiResponse<Unit>> =
        respond(ErrorCode.UNSUPPORTED_MEDIA_TYPE)

    @ExceptionHandler(HttpRequestMethodNotSupportedException::class)
    fun handleMethod(ex: HttpRequestMethodNotSupportedException): ResponseEntity<ApiResponse<Unit>> =
        respond(ErrorCode.METHOD_NOT_ALLOWED)

    @ExceptionHandler(AuctionException::class)
    fun handleAuctionException(ex: AuctionException): ResponseEntity<ApiResponse<Unit>> {
        val errorCode = when (ex) {
            is DutchPurchaseConflictException -> ErrorCode.DUTCH_PURCHASE_CONFLICT
            is DutchPriceChangedException -> ErrorCode.DUTCH_PURCHASE_CONFLICT
            is ConcurrentFirstCommitmentException -> ErrorCode.INVALID_AUCTION_STATE
            is AuctionCancellationException -> ErrorCode.AUCTION_CANCELLATION_FAILED
            is AuctionNotFoundException -> ErrorCode.AUCTION_NOT_FOUND
            is BidNotFoundException -> ErrorCode.BID_NOT_FOUND
            is InvalidAuctionStateException -> ErrorCode.INVALID_AUCTION_STATE
            is InvalidAuctionTimeException -> ErrorCode.INVALID_AUCTION_TIME
            is InvalidDepositException -> ErrorCode.INVALID_DEPOSIT
            is InvalidReservePriceException -> ErrorCode.INVALID_RESERVE_PRICE
            is RevealMismatchException -> ErrorCode.REVEAL_MISMATCH
            is UnauthorizedAuctionActionException -> ErrorCode.UNAUTHORIZED_ACTION
            is InvalidAuctionTypeException -> ErrorCode.INVALID_AUCTION_TYPE
        }
        return respond(errorCode, ex.message ?: errorCode.message)
    }

    /**
     * Database constraint errors arrive wrapped (Exposed/Spring); map them by SQLState:
     * unique violation -> 409, foreign-key violation (principal no longer exists) -> 401 (V6).
     * Everything else: generic 500 with a traceId, details only in the server log.
     */
    @ExceptionHandler(Exception::class)
    fun handleGenericException(ex: Exception): ResponseEntity<ApiResponse<Unit>> {
        val state = sqlState(ex)
        when (state) {
            "23505" -> return respond(ErrorCode.DATA_INTEGRITY_VIOLATION)
            "23503", "23506" -> return respond(ErrorCode.UNAUTHENTICATED)
        }
        // 4.1: database unreachable (primary down, failover in progress, pool timeout) is a
        // temporary condition: 503 + Retry-After instead of a generic 500.
        if (state?.startsWith("08") == true || isConnectionFailure(ex)) {
            logger.warn("Database unavailable: {}", ex.javaClass.simpleName)
            return ResponseEntity.status(ErrorCode.SERVICE_OVERLOADED.httpStatus)
                .header(HttpHeaders.RETRY_AFTER, "2")
                .body(ApiResponse.error(ErrorCode.SERVICE_OVERLOADED, "Database temporarily unavailable, please retry"))
        }
        val traceId = UUID.randomUUID().toString()
        logger.error("Unhandled error traceId={}", traceId, ex)
        return respond(ErrorCode.UNCATEGORIZED_EXCEPTION, "Internal server error (traceId=$traceId)")
    }

    private fun isConnectionFailure(ex: Throwable): Boolean =
        generateSequence(ex) { it.cause }.take(10).any {
            it is java.sql.SQLTransientConnectionException ||
                it is java.net.ConnectException ||
                it.javaClass.simpleName == "CannotGetJdbcConnectionException" ||
                it.javaClass.simpleName == "CannotCreateTransactionException"
        }

    private fun sqlState(ex: Throwable): String? =
        generateSequence(ex) { it.cause }.take(10)
            .filterIsInstance<SQLException>()
            .firstNotNullOfOrNull { it.sqlState }

    private fun respond(code: ErrorCode, message: String = code.message): ResponseEntity<ApiResponse<Unit>> =
        ResponseEntity.status(code.httpStatus).body(ApiResponse.error(code, message))
}
