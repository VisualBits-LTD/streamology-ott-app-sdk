import Foundation
import HTTPTypes
import OpenAPIRuntime

public typealias TokenProvider = @Sendable () async -> String?

/// Adds the viewer's bearer token and converts every non-2xx response into a typed ApiError,
/// so callers never depend on how the generator models undocumented/default responses.
struct AuthAndErrorMiddleware: ClientMiddleware {
    let tokenProvider: TokenProvider

    func intercept(
        _ request: HTTPRequest,
        body: HTTPBody?,
        baseURL: URL,
        operationID: String,
        next: @Sendable (HTTPRequest, HTTPBody?, URL) async throws -> (HTTPResponse, HTTPBody?)
    ) async throws -> (HTTPResponse, HTTPBody?) {
        var request = request
        if let token = await tokenProvider(), !token.isEmpty {
            request.headerFields[.authorization] = "Bearer \(token)"
        }
        let (response, responseBody) = try await next(request, body, baseURL)
        guard !(200..<300).contains(response.status.code) else { return (response, responseBody) }
        var data = Data()
        if let responseBody {
            data = (try? await Data(collecting: responseBody, upTo: 1 << 20)) ?? Data()
        }
        throw StreamologyError.api(ApiError.parse(status: response.status.code, body: data))
    }
}
