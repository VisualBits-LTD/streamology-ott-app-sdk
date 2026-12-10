import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/// Sample pattern for customer tests: serve `fixtures/mock-proxy/*.json` through a URLProtocol stub,
/// so the real generated client and wrapper run end to end without a network.
final class StubURLProtocol: URLProtocol {
    struct Stub {
        var status: Int = 200
        var fixture: String?
        var body: Data?
        var headers: [String: String] = ["Content-Type": "application/json"]
        var error: URLError?
    }

    nonisolated(unsafe) static var handler: ((URLRequest) -> Stub)?
    nonisolated(unsafe) static var requests: [URLRequest] = []
    private static let lock = NSLock()

    static func reset(_ handler: @escaping (URLRequest) -> Stub) {
        lock.lock(); defer { lock.unlock() }
        self.handler = handler
        requests = []
    }

    static func session() -> URLSession {
        let cfg = URLSessionConfiguration.ephemeral
        cfg.protocolClasses = [StubURLProtocol.self]
        return URLSession(configuration: cfg)
    }

    static func fixtureData(_ name: String) throws -> Data {
        var dir = URL(fileURLWithPath: #filePath)
        for _ in 0..<6 { dir.deleteLastPathComponent() } // up to the repo root
        let base = ProcessInfo.processInfo.environment["MOCK_PROXY_FIXTURES"].map { URL(fileURLWithPath: $0) }
            ?? dir.appendingPathComponent("fixtures/mock-proxy")
        return try Data(contentsOf: base.appendingPathComponent(name + ".json"))
    }

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        Self.lock.lock()
        // URLSession moves the body to a stream; keep a readable copy for assertions.
        var recorded = request
        if recorded.httpBody == nil, let stream = request.httpBodyStream {
            stream.open()
            var data = Data()
            let buf = UnsafeMutablePointer<UInt8>.allocate(capacity: 1024)
            while stream.hasBytesAvailable {
                let n = stream.read(buf, maxLength: 1024)
                if n <= 0 { break }
                data.append(buf, count: n)
            }
            buf.deallocate(); stream.close()
            recorded.httpBody = data
        }
        Self.requests.append(recorded)
        let stub = Self.handler?(request) ?? Stub(status: 500)
        Self.lock.unlock()

        if let error = stub.error {
            client?.urlProtocol(self, didFailWithError: error)
            return
        }
        let body = stub.body ?? (try? stub.fixture.map(Self.fixtureData)) ?? Data()
        let response = HTTPURLResponse(url: request.url!, statusCode: stub.status, httpVersion: "HTTP/1.1", headerFields: stub.headers)!
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        client?.urlProtocol(self, didLoad: body)
        client?.urlProtocolDidFinishLoading(self)
    }

    override func stopLoading() {}
}
