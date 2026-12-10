package live.streamology.ott.sdk

/**
 * Stable error codes, mirroring Console-UI `src/sdk/errors.ts`. HTTP failures use the server's
 * problem `code` when present, otherwise one derived from the status. Codes are plain strings so a
 * newer server code never breaks decoding; applications branch on [StreamologyError.code].
 */
object ErrorCodes {
    const val BAD_REQUEST = "bad_request"
    const val UNAUTHENTICATED = "unauthenticated"
    const val FORBIDDEN = "forbidden"
    const val NOT_FOUND = "not_found"
    const val METHOD_NOT_ALLOWED = "method_not_allowed"
    const val CONFLICT = "conflict"
    const val PRECONDITION_FAILED = "precondition_failed"
    const val VALIDATION_FAILED = "validation_failed"
    const val PRECONDITION_REQUIRED = "precondition_required"
    const val RATE_LIMITED = "rate_limited"
    const val SERVER_ERROR = "server_error"
    const val APPLY_FAILED = "apply_failed"
    const val SERVICE_UNAVAILABLE = "service_unavailable"
    const val NETWORK_ERROR = "network_error"
    const val INVALID_RESPONSE = "invalid_response"

    private val byStatus = mapOf(
        400 to BAD_REQUEST, 401 to UNAUTHENTICATED, 403 to FORBIDDEN, 404 to NOT_FOUND,
        405 to METHOD_NOT_ALLOWED, 409 to CONFLICT, 412 to PRECONDITION_FAILED, 422 to VALIDATION_FAILED,
        428 to PRECONDITION_REQUIRED, 429 to RATE_LIMITED, 502 to APPLY_FAILED, 503 to SERVICE_UNAVAILABLE,
    )

    fun forStatus(status: Int): String = byStatus[status] ?: if (status >= 500) SERVER_ERROR else BAD_REQUEST
}

/** Base class for every SDK failure, so callers can branch on [code] alone. */
sealed class StreamologyError(val code: String, message: String, cause: Throwable? = null) : Exception(message, cause)

/** The API (or proxy) answered with a non-success status. */
class ApiError(
    val status: Int,
    message: String,
    code: String = ErrorCodes.forStatus(status),
    /** Seconds from `Retry-After`, or 0. */
    val retryAfter: Int = 0,
    /** Validation messages keyed by dotted request paths. */
    val fields: Map<String, List<String>> = emptyMap(),
) : StreamologyError(code, message)

/** The request never produced an HTTP response (offline, DNS, TLS, timeout). */
class NetworkError(cause: Throwable? = null) :
    StreamologyError(ErrorCodes.NETWORK_ERROR, "The request could not reach the Streamology API.", cause)

/**
 * The response did not match the documented contract. [reason] never contains response values,
 * which may be customer data.
 */
class ResponseValidationError(val reason: String, cause: Throwable? = null) :
    StreamologyError(ErrorCodes.INVALID_RESPONSE, "The Streamology API returned an invalid response: $reason.", cause)
