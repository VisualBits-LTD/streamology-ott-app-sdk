import Foundation
import StreamologyAPI

/// Sample pattern for customer tests: a URLProtocol that serves fixtures/mock-proxy/*.json as the
/// proxy and records requests. Register routes per test, then build a client on `configuration`.
final class MockProxy: URLProtocol {
    struct Route {
        let status: Int
        let fixture: String?
        var contentType = "application/json"
    }

    nonisolated(unsafe) static var routes: [String: Route] = [:]   // key: "METHOD /path"
    nonisolated(unsafe) static var requests: [URLRequest] = []
    nonisolated(unsafe) static var failure: URLError?

    static func reset() { routes = [:]; requests = []; failure = nil }

    static var configuration: URLSessionConfiguration {
        let c = URLSessionConfiguration.ephemeral
        c.protocolClasses = [MockProxy.self]
        return c
    }

    static func fixture(_ name: String) throws -> Data {
        let bundle = Bundle(for: MockProxy.self)
        guard let url = bundle.url(forResource: name, withExtension: "json", subdirectory: "mock-proxy") else {
            throw URLError(.fileDoesNotExist)
        }
        return try Data(contentsOf: url)
    }

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }
    override func stopLoading() {}

    override func startLoading() {
        // URLSession moves request bodies into a stream; capture it so tests can assert on it.
        var recorded = request
        if recorded.httpBody == nil, let stream = request.httpBodyStream {
            stream.open()
            var data = Data()
            var buffer = [UInt8](repeating: 0, count: 4096)
            while stream.hasBytesAvailable {
                let n = stream.read(&buffer, maxLength: buffer.count)
                if n <= 0 { break }
                data.append(buffer, count: n)
            }
            stream.close()
            recorded.httpBody = data
        }
        Self.requests.append(recorded)

        if let failure = Self.failure {
            client?.urlProtocol(self, didFailWithError: failure)
            return
        }
        let key = "\(request.httpMethod ?? "GET") \(request.url?.path ?? "")"
        guard let route = Self.routes[key] else {
            client?.urlProtocol(self, didFailWithError: URLError(.resourceUnavailable))
            return
        }
        let body = route.fixture.flatMap { try? Self.fixture($0) } ?? Data()
        let response = HTTPURLResponse(
            url: request.url!, statusCode: route.status, httpVersion: "HTTP/1.1",
            headerFields: ["Content-Type": route.contentType]
        )!
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        client?.urlProtocol(self, didLoad: body)
        client?.urlProtocolDidFinishLoading(self)
    }
}
