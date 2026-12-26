import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif
import OTTGeneratedAPI

// The generated model `Stream` collides with Foundation.Stream, so the app uses these aliases.
public typealias OTTStream = OTTGeneratedAPI.Stream
public typealias OTTStreamList = OTTGeneratedAPI.StreamList
public typealias OTTClip = OTTGeneratedAPI.Clip
public typealias OTTClipList = OTTGeneratedAPI.ClipList
public typealias OTTClipMedia = OTTGeneratedAPI.ClipMedia
public typealias OTTStreamStatus = OTTGeneratedAPI.StreamStatus
public typealias OTTPlayerConfig = OTTGeneratedAPI.PlayerConfigDocument
public typealias OTTPagination = OTTGeneratedAPI.Pagination

public struct OTTLoginResult: Sendable, Equatable {
    public let token: String
    public let expiresIn: Int
}

public enum OTTTagMatch: String, Sendable { case all, any }

/// Thin wrapper over the generated client: base URL, bearer token provider, timeouts, retry of
/// idempotent GETs, and the stable `OTTError` model. Login is not in the curated contract (it is a
/// proxy route), so it is a small hand-written call here.
public final class OTTClient: @unchecked Sendable {
    public typealias TokenProvider = @Sendable () -> String?

    private let baseURL: String
    private let session: URLSession
    private let configuration: OTTAPIConfiguration
    private let maxRetries: Int
    private let retryDelay: TimeInterval

    /// - Parameters:
    ///   - baseURL: proxy base URL (HTTPS), from the app config.
    ///   - tokenProvider: called per request so token refresh/sign-out takes effect immediately.
    ///   - session: inject a session with a `URLProtocol` stub in tests.
    public init(
        baseURL: URL,
        timeout: TimeInterval = 15,
        tokenProvider: @escaping TokenProvider = { nil },
        session: URLSession? = nil,
        maxRetries: Int = 2,
        retryDelay: TimeInterval = 0.5
    ) {
        var base = baseURL.absoluteString
        while base.hasSuffix("/") { base.removeLast() }
        self.baseURL = base
        if let session {
            self.session = session
        } else {
            let cfg = URLSessionConfiguration.default
            cfg.timeoutIntervalForRequest = timeout
            cfg.timeoutIntervalForResource = timeout * 2
            self.session = URLSession(configuration: cfg)
        }
        self.configuration = OTTAPIConfiguration(basePath: base, session: self.session, tokenProvider: tokenProvider)
        self.maxRetries = maxRetries
        self.retryDelay = retryDelay
    }

    // MARK: Auth

    /// `POST /auth/login` on the proxy. Returns the viewer token; the caller stores it.
    public func login(username: String, password: String) async throws -> OTTLoginResult {
        guard let url = URL(string: baseURL + "/auth/login") else {
            throw OTTError(code: .invalidResponse, message: "Invalid server URL")
        }
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        request.httpBody = try JSONSerialization.data(withJSONObject: ["username": username, "password": password])
        do {
            let (data, response) = try await session.data(for: request)
            guard let http = response as? HTTPURLResponse else {
                throw OTTError(code: .invalidResponse, message: "No HTTP response")
            }
            guard (200..<300).contains(http.statusCode) else { throw Self.problem(status: http.statusCode, data: data) }
            guard let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                  let token = json["token"] as? String, !token.isEmpty
            else { throw OTTError(code: .invalidResponse, status: http.statusCode, message: "Malformed login response") }
            return OTTLoginResult(token: token, expiresIn: (json["expires_in"] as? Int) ?? 0)
        } catch let error as OTTError {
            throw error
        } catch {
            throw Self.map(transport: error)
        }
    }

    // MARK: Streams

    public func streams(search: String? = nil, tag: String? = nil, tags: [String]? = nil,
                        tagMatch: OTTTagMatch? = nil, sort: StreamsAPI.Sort_listStreams? = nil, enabled: Bool? = nil,
                        location: Int? = nil, region: String? = nil, bbox: String? = nil,
                        page: Int? = nil, results: Int? = nil) async throws -> OTTStreamList {
        let match = tagMatch.flatMap { StreamsAPI.TagMatch_listStreams(rawValue: $0.rawValue) }
        return try await call { [configuration] in
            try await StreamsAPI.listStreams(page: page, results: results, tag: tag, tags: tags, tagMatch: match,
                                             search: search, sort: sort, enabled: enabled, location: location,
                                             region: region, bbox: bbox, apiConfiguration: configuration)
        }
    }

    /// Live status of up to 100 distinct stream names; names that are not project streams are omitted.
    public func streamStatuses(names: Set<String>) async throws -> [OTTStreamStatus] {
        try await call { [configuration] in
            try await StreamsAPI.getStreamsStatus(names: names, apiConfiguration: configuration)
        }.data
    }

    public func streamStatus(name: String) async throws -> OTTStreamStatus {
        try await call { [configuration] in
            try await StreamsAPI.getStreamStatus(name: name, apiConfiguration: configuration)
        }.data
    }

    // MARK: Players

    /// Remote configuration of the player the proxy's app token is bound to.
    public func playerConfig() async throws -> OTTPlayerConfig {
        try await call { [configuration] in
            try await PlayersAPI.getPlayerConfig(apiConfiguration: configuration)
        }.data
    }

    /// Stream detail including public playback URLs (`urls`).
    public func stream(name: String) async throws -> OTTStream {
        try await call { [configuration] in
            try await StreamsAPI.getStream(name: name, apiConfiguration: configuration)
        }.data
    }

    // MARK: Clips

    public func clips(stream: String? = nil, tag: String? = nil, tags: [String]? = nil, tagMatch: OTTTagMatch? = nil,
                      search: String? = nil, sort: ClipsAPI.Sort_listClips? = nil, from: String? = nil, to: String? = nil,
                      status: ClipsAPI.Status_listClips? = nil, includeDrafts: Bool = false,
                      page: Int? = nil, results: Int? = nil) async throws -> OTTClipList {
        let include = includeDrafts ? "drafts" : nil
        let match = tagMatch.flatMap { ClipsAPI.TagMatch_listClips(rawValue: $0.rawValue) }
        return try await call { [configuration] in
            try await ClipsAPI.listClips(page: page, results: results, stream: stream, tag: tag, tags: tags,
                                         tagMatch: match, search: search, sort: sort, from: from, to: to,
                                         status: status, include: include, apiConfiguration: configuration)
        }
    }

    public func clip(id: Int) async throws -> OTTClip {
        try await call { [configuration] in try await ClipsAPI.getClip(id: id, apiConfiguration: configuration) }.data
    }

    /// Signed, expiring URLs. Never cache; refetch after `expiresAt`.
    public func clipMedia(id: Int) async throws -> OTTClipMedia {
        try await call { [configuration] in try await ClipsAPI.getClipMedia(id: id, apiConfiguration: configuration) }.data
    }

    // MARK: Plumbing

    /// Runs a generated call, retrying retryable failures (GET only), and maps errors to `OTTError`.
    private func call<T>(_ operation: @escaping () async throws -> T) async throws -> T {
        var attempt = 0
        while true {
            do {
                return try await operation()
            } catch {
                let mapped = Self.map(error)
                if mapped.isRetryable, mapped.code != .rateLimited, attempt < maxRetries, !Task.isCancelled {
                    attempt += 1
                    try? await Task.sleep(nanoseconds: UInt64(retryDelay * Double(attempt) * 1_000_000_000))
                    continue
                }
                throw mapped
            }
        }
    }

    static func map(_ error: Error) -> OTTError {
        if let ott = error as? OTTError { return ott }
        if error is CancellationError { return OTTError(code: .unknown, message: "Cancelled") }
        guard let response = error as? ErrorResponse else { return map(transport: error) }
        guard case let .error(status, data, _, underlying) = response else { return map(transport: error) }
        if let url = underlying as? URLError { return map(transport: url) }
        if (200..<300).contains(status) {
            return OTTError(code: .invalidResponse, status: status, message: "The server sent an unexpected response.")
        }
        if status < 0 { return map(transport: underlying) }
        return problem(status: status, data: data)
    }

    static func map(transport error: Error) -> OTTError {
        if let url = error as? URLError {
            switch url.code {
            case .timedOut: return OTTError(code: .timeout, message: "The request timed out.")
            case .notConnectedToInternet, .networkConnectionLost, .dataNotAllowed, .cannotFindHost,
                 .cannotConnectToHost, .internationalRoamingOff:
                return OTTError(code: .offline, message: "You appear to be offline.")
            default: return OTTError(code: .offline, message: "Network error: \(url.localizedDescription)")
            }
        }
        return OTTError(code: .unknown, message: error.localizedDescription)
    }

    /// RFC 9457 problem body -> stable code; falls back to a status-derived code for non-problem bodies.
    static func problem(status: Int, data: Data?) -> OTTError {
        var detail: String?
        var code: OTTErrorCode?
        if let data, let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
            code = (json["code"] as? String).flatMap(OTTErrorCode.init(rawValue:))
            detail = (json["detail"] as? String) ?? (json["title"] as? String)
        }
        let resolved = code ?? fallbackCode(status)
        return OTTError(code: resolved, status: status, message: detail ?? defaultMessage(resolved))
    }

    private static func fallbackCode(_ status: Int) -> OTTErrorCode {
        switch status {
        case 400: return .badRequest
        case 401: return .unauthenticated
        case 403: return .forbidden
        case 404: return .notFound
        case 405: return .methodNotAllowed
        case 409: return .conflict
        case 412: return .preconditionFailed
        case 422: return .validationFailed
        case 428: return .preconditionRequired
        case 429: return .rateLimited
        case 502, 503, 504: return .serviceUnavailable
        case 500...: return .serverError
        default: return .unknown
        }
    }

    private static func defaultMessage(_ code: OTTErrorCode) -> String {
        switch code {
        case .unauthenticated: return "Please sign in again."
        case .forbidden: return "You do not have access to this content."
        case .notFound: return "That item was not found."
        case .rateLimited: return "Too many requests. Try again shortly."
        case .serviceUnavailable, .serverError: return "The service is unavailable. Try again later."
        default: return "Something went wrong."
        }
    }
}
