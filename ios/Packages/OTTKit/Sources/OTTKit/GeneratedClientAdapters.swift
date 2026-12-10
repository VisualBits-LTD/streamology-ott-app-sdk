import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif
import OTTGeneratedAPI

// Plugs the app's URLSession and bearer token into the generated client without touching generated code.

final class OTTAPIConfiguration: OTTGeneratedAPIAPIConfiguration, @unchecked Sendable {
    let session: URLSession

    init(basePath: String, session: URLSession, tokenProvider: @escaping OTTClient.TokenProvider) {
        self.session = session
        super.init(
            basePath: basePath,
            requestBuilderFactory: OTTRequestBuilderFactory(),
            interceptor: OTTAuthInterceptor(tokenProvider: tokenProvider)
        )
    }
}

final class OTTRequestBuilder<T: Decodable>: URLSessionDecodableRequestBuilder<T>, @unchecked Sendable {
    override func createURLSession() -> URLSessionProtocol {
        (apiConfiguration as? OTTAPIConfiguration)?.session ?? super.createURLSession()
    }
}

final class OTTRequestBuilderFactory: RequestBuilderFactory {
    func getNonDecodableBuilder<T>() -> RequestBuilder<T>.Type { URLSessionRequestBuilder<T>.self }
    func getBuilder<T: Decodable>() -> RequestBuilder<T>.Type { OTTRequestBuilder<T>.self }
}

/// Reads the token on every request so sign-out and renewal apply immediately.
final class OTTAuthInterceptor: OpenAPIInterceptor {
    private let tokenProvider: OTTClient.TokenProvider
    init(tokenProvider: @escaping OTTClient.TokenProvider) { self.tokenProvider = tokenProvider }

    func intercept<T>(urlRequest: URLRequest, urlSession: URLSessionProtocol, requestBuilder: RequestBuilder<T>,
                      completion: @escaping (Result<URLRequest, Error>) -> Void) {
        var request = urlRequest
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        if let token = tokenProvider(), !token.isEmpty {
            request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        completion(.success(request))
    }

    func retry<T>(urlRequest: URLRequest, urlSession: URLSessionProtocol, requestBuilder: RequestBuilder<T>,
                  data: Data?, response: URLResponse?, error: Error, completion: @escaping (OpenAPIInterceptorRetry) -> Void) {
        completion(.dontRetry) // retries are owned by OTTClient.call so they map to the stable error model
    }
}
