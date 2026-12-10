package com.streamology.ott.client

/**
 * Stable error model, mirroring the Streamology web SDK semantics: every failure a caller sees is one of
 * three types, so UI code maps them to states without inspecting transport details.
 *  - [ApiError]: the server answered non-2xx (RFC 9457 problem document with a stable `code`).
 *  - [NetworkError]: no usable response (offline, DNS, TLS, timeout).
 *  - [ResponseValidationError]: 2xx but the body does not match the contract.
 */
sealed class SdkException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /** Machine-stable code; identical across platforms. */
    abstract val code: String
}

class ApiError(
    val status: Int,
    override val code: String,
    val title: String,
    val detail: String? = null,
    val errors: Map<String, List<String>> = emptyMap(),
) : SdkException(detail ?: title) {
    val isUnauthenticated get() = status == 401 || code == "unauthenticated"
    val isNotFound get() = status == 404
    val isRetryable get() = status == 502 || status == 503 || status == 504 || status == 429
}

class NetworkError(cause: Throwable) : SdkException(cause.message ?: "Network error", cause) {
    override val code = "network_error"
}

class ResponseValidationError(cause: Throwable, val bodyExcerpt: String? = null) :
    SdkException("Response did not match the API contract: ${cause.message}", cause) {
    override val code = "response_validation_error"
}

/** Fallback when the error body is not a problem document (e.g. an HTML page from a gateway). */
internal fun stableCodeForStatus(status: Int): String = when (status) {
    400 -> "bad_request"
    401 -> "unauthenticated"
    403 -> "forbidden"
    404 -> "not_found"
    405 -> "method_not_allowed"
    409 -> "conflict"
    412 -> "precondition_failed"
    422 -> "validation_failed"
    428 -> "precondition_required"
    429 -> "rate_limited"
    502, 503, 504 -> "service_unavailable"
    in 500..599 -> "server_error"
    else -> "bad_request"
}
