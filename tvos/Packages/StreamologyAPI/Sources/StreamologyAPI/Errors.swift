import Foundation

/// Stable problem codes from contract/openapi.yaml (Problem.code); mirrors the Streamology web SDK.
public enum ApiErrorCode: String, Sendable {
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
    case unknown

    /// Used when the body is not a problem document (e.g. a bare gateway error).
    static func fallback(forStatus status: Int) -> ApiErrorCode {
        switch status {
        case 400: return .badRequest
        case 401: return .unauthenticated
        case 403: return .forbidden
        case 404: return .notFound
        case 405: return .methodNotAllowed
        case 429: return .rateLimited
        case 502, 503, 504: return .serviceUnavailable
        case 500...: return .serverError
        default: return .unknown
        }
    }
}

/// The server answered with a non-2xx RFC 9457 problem document.
public struct ApiError: Error, Sendable, Equatable {
    public let status: Int
    public let code: ApiErrorCode
    public let title: String
    public let detail: String?
    public let errors: [String: [String]]

    private struct Problem: Decodable {
        let title: String?
        let status: Int?
        let detail: String?
        let code: String?
        let errors: [String: [String]]?
    }

    static func parse(status: Int, body: Data) -> ApiError {
        let problem = try? JSONDecoder().decode(Problem.self, from: body)
        let code = problem?.code.flatMap(ApiErrorCode.init(rawValue:)) ?? .fallback(forStatus: status)
        return ApiError(
            status: status,
            code: code,
            title: problem?.title ?? HTTPURLResponse.localizedString(forStatusCode: status),
            detail: problem?.detail,
            errors: problem?.errors ?? [:]
        )
    }
}

/// The request never produced a response (offline, DNS, TLS, timeout).
public struct NetworkError: Error, Sendable {
    public let underlying: String
    public let isOffline: Bool
    public let isTimeout: Bool

    public init(underlying: String, isOffline: Bool = false, isTimeout: Bool = false) {
        self.underlying = underlying
        self.isOffline = isOffline
        self.isTimeout = isTimeout
    }
}

/// A 2xx response did not match the contract.
public struct ResponseValidationError: Error, Sendable {
    public let underlying: String

    public init(underlying: String) { self.underlying = underlying }
}

/// The three failure classes the app maps to user states, as in the Streamology web SDK.
public enum StreamologyError: Error, Sendable {
    case api(ApiError)
    case network(NetworkError)
    case responseValidation(ResponseValidationError)

    public var isRetryable: Bool {
        switch self {
        case .network: return true
        case .api(let e): return e.code == .serviceUnavailable || e.code == .rateLimited
        case .responseValidation: return false
        }
    }
}
