import Foundation
import OpenAPIRuntime
import OpenAPIURLSession

/// Thin wrapper over the generated client: baseUrl + token provider, stable error model,
/// one retry for transient failures, and login via the proxy's POST /auth/login.
/// Mirrors Console-UI/src/sdk semantics (bearer token, ApiError / NetworkError / ResponseValidationError).
public final class StreamologyClient: Sendable {
    private let baseURL: URL
    private let session: URLSession
    private let client: Client
    private let maxRetries: Int

    /// - Parameter sessionConfiguration: tests inject a configuration with a stub URLProtocol.
    public init(
        baseURL: URL,
        timeout: TimeInterval = 15,
        maxRetries: Int = 1,
        sessionConfiguration: URLSessionConfiguration = .default,
        tokenProvider: @escaping TokenProvider
    ) {
        sessionConfiguration.timeoutIntervalForRequest = timeout
        sessionConfiguration.timeoutIntervalForResource = timeout * 4
        let session = URLSession(configuration: sessionConfiguration)
        self.baseURL = baseURL
        self.session = session
        self.maxRetries = maxRetries
        self.client = Client(
            serverURL: baseURL,
            transport: URLSessionTransport(configuration: .init(session: session)),
            middlewares: [AuthAndErrorMiddleware(tokenProvider: tokenProvider)]
        )
    }

    // MARK: Auth

    /// POST {baseUrl}/auth/login; returns the short-lived viewer token (never the Console app token).
    public func login(username: String, password: String) async throws -> LoginResult {
        struct Body: Encodable { let username: String; let password: String }
        struct Response: Decodable { let token: String; let expiresIn: Int }
        var request = URLRequest(url: baseURL.appendingPathComponent("auth/login"))
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        request.httpBody = try JSONEncoder().encode(Body(username: username, password: password))
        return try await call {
            let (data, response) = try await self.session.data(for: request)
            let status = (response as? HTTPURLResponse)?.statusCode ?? 0
            guard (200..<300).contains(status) else {
                throw StreamologyError.api(ApiError.parse(status: status, body: data))
            }
            let decoder = JSONDecoder()
            decoder.keyDecodingStrategy = .convertFromSnakeCase
            let r = try decoder.decode(Response.self, from: data)
            return LoginResult(token: r.token, expiresIn: r.expiresIn)
        }
    }

    // MARK: Streams

    public func listStreams(page: Int? = nil, results: Int? = nil, tag: String? = nil, search: String? = nil) async throws -> Page<LiveStream> {
        try await call {
            let out = try await self.client.listStreams(.init(query: .init(page: page, results: results, tag: tag, search: search)))
            let list = try out.ok.body.json
            return Page(items: try Self.convert(list.data), pagination: try Self.convert(list.meta))
        }
    }

    public func stream(name: String) async throws -> LiveStream {
        try await call {
            let out = try await self.client.getStream(.init(path: .init(name: name)))
            return try Self.convert(try out.ok.body.json.data)
        }
    }

    // MARK: Clips

    /// `includeMedia` embeds signed thumbnail/video URLs (the response is then uncacheable).
    public func listClips(page: Int? = nil, results: Int? = nil, stream: String? = nil, tag: String? = nil, query: String? = nil, includeMedia: Bool = false) async throws -> Page<Clip> {
        try await call {
            let out = try await self.client.listClips(.init(query: .init(
                page: page, results: results, stream: stream, tag: tag, q: query,
                include: includeMedia ? .media : nil
            )))
            let list = try out.ok.body.json
            return Page(items: try Self.convert(list.data), pagination: try Self.convert(list.meta))
        }
    }

    public func clip(id: Int) async throws -> Clip {
        try await call {
            let out = try await self.client.getClip(.init(path: .init(id: id)))
            return try Self.convert(try out.ok.body.json.data)
        }
    }

    /// Signed URLs expire (`expiresAt`); fetch again rather than caching.
    public func clipMedia(id: Int) async throws -> ClipMedia {
        try await call {
            let out = try await self.client.getClipMedia(.init(path: .init(id: id)))
            return try Self.convert(try out.ok.body.json.data)
        }
    }

    // MARK: Internals

    /// Runs `operation`, maps every failure to StreamologyError and retries transient ones.
    private func call<T>(_ operation: () async throws -> T) async throws -> T {
        var attempt = 0
        while true {
            do {
                return try await operation()
            } catch {
                let mapped = Self.map(error)
                attempt += 1
                guard attempt <= maxRetries, mapped.isRetryable else { throw mapped }
                try? await Task.sleep(nanoseconds: 300_000_000 * UInt64(attempt))
            }
        }
    }

    static func map(_ error: Error) -> StreamologyError {
        if let e = error as? StreamologyError { return e }
        if let e = error as? ClientError { return map(e.underlyingError) }
        if let e = error as? URLError {
            return .network(NetworkError(
                underlying: e.localizedDescription,
                isOffline: e.code == .notConnectedToInternet || e.code == .dataNotAllowed,
                isTimeout: e.code == .timedOut
            ))
        }
        if error is DecodingError || error is ResponseValidationError {
            return .responseValidation(ResponseValidationError(underlying: String(describing: error)))
        }
        if let e = error as? URLSessionTransportError, case .noResponse = e {
            return .network(NetworkError(underlying: String(describing: e), isOffline: false, isTimeout: false))
        }
        // Unrecognised runtime errors mean the exchange failed before a valid response existed.
        return .network(NetworkError(underlying: String(describing: error), isOffline: false, isTimeout: false))
    }

    /// Generated payload -> domain model via JSON, tolerant of allOf/nullable wrapper shapes.
    private static func convert<In: Encodable, Out: Decodable>(_ value: In) throws -> Out {
        do {
            let encoder = JSONEncoder()
            encoder.dateEncodingStrategy = .iso8601
            let decoder = JSONDecoder()
            decoder.keyDecodingStrategy = .convertFromSnakeCase
            decoder.dateDecodingStrategy = .iso8601
            return try decoder.decode(Out.self, from: try encoder.encode(value))
        } catch {
            throw StreamologyError.responseValidation(ResponseValidationError(underlying: String(describing: error)))
        }
    }
}
