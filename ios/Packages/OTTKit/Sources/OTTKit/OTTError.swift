import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/// Stable error codes shared with the proxy contract and the Streamology web SDK semantics
/// (`proxy/CONTRACT.md`, `contract/openapi.yaml` Problem.code). The last three are client-side.
public enum OTTErrorCode: String, Sendable, Equatable {
    case badRequest = "bad_request"
    case unauthenticated
    case forbidden
    case notFound = "not_found"
    case methodNotAllowed = "method_not_allowed"
    case conflict
    case preconditionFailed = "precondition_failed"
    case validationFailed = "validation_failed"
    case preconditionRequired = "precondition_required"
    case rateLimited = "rate_limited"
    case serverError = "server_error"
    case applyFailed = "apply_failed"
    case serviceUnavailable = "service_unavailable"
    case offline
    case timeout
    case invalidResponse = "invalid_response"
    case unknown
}

public struct OTTError: Error, Sendable, Equatable, LocalizedError {
    public let code: OTTErrorCode
    /// HTTP status, or nil for transport failures.
    public let status: Int?
    public let message: String

    public init(code: OTTErrorCode, status: Int? = nil, message: String) {
        self.code = code
        self.status = status
        self.message = message
    }

    public var errorDescription: String? { message }

    /// Worth retrying automatically or offering a retry button.
    public var isRetryable: Bool {
        switch code {
        case .offline, .timeout, .serviceUnavailable, .serverError, .rateLimited: return true
        default: return false
        }
    }

    /// The viewer must sign in again.
    public var requiresLogin: Bool { code == .unauthenticated }
}
