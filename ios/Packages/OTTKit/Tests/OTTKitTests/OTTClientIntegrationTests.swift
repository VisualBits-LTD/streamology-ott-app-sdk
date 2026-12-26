import XCTest
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif
@testable import OTTKit

/// Integration tests: the real generated client + OTTClient wrapper against `fixtures/mock-proxy/`.
/// They check the client talks the proxy contract correctly. No UI or app-function tests.
/// To extend: add a fixture (or inline body) in a `StubURLProtocol.reset` handler and assert the
/// request path/query/headers and the decoded result or mapped `OTTError`.
final class OTTClientIntegrationTests: XCTestCase {
    private let base = URL(string: "https://proxy.example.com")!

    private func client(token: String? = "PLACEHOLDER-viewer-token", retries: Int = 0) -> OTTClient {
        OTTClient(baseURL: base, tokenProvider: { token }, session: StubURLProtocol.session(),
                  maxRetries: retries, retryDelay: 0.01)
    }

    private func query(_ request: URLRequest) -> [URLQueryItem] {
        URLComponents(url: request.url!, resolvingAgainstBaseURL: false)?.queryItems ?? []
    }

    func testAppConfigExampleLoads() throws {
        var dir = URL(fileURLWithPath: #filePath)
        for _ in 0..<6 { dir.deleteLastPathComponent() }
        let data = try Data(contentsOf: dir.appendingPathComponent("examples/config/ios.app.config.json"))
        let json = try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
        let proxy = try XCTUnwrap(json["proxy"] as? [String: Any])
        let url = try XCTUnwrap(URL(string: try XCTUnwrap(proxy["baseUrl"] as? String)))
        XCTAssertEqual(url.scheme, "https")
        XCTAssertNil(json["token"], "config must carry no secrets")
    }

    func testLoginPostsCredentialsAndParsesToken() async throws {
        StubURLProtocol.reset { _ in .init(fixture: "auth-login") }
        let result = try await client(token: nil).login(username: "viewer", password: "pw")
        XCTAssertEqual(result.token, "PLACEHOLDER-viewer-token")
        XCTAssertEqual(result.expiresIn, 3600)
        let req = try XCTUnwrap(StubURLProtocol.requests.first)
        XCTAssertEqual(req.httpMethod, "POST")
        XCTAssertEqual(req.url?.path, "/auth/login")
        let body = try XCTUnwrap(JSONSerialization.jsonObject(with: try XCTUnwrap(req.httpBody)) as? [String: String])
        XCTAssertEqual(body, ["username": "viewer", "password": "pw"])
    }

    func testLoginFailureMapsToUnauthenticated() async {
        StubURLProtocol.reset { _ in .init(status: 401, fixture: "error-401", headers: ["Content-Type": "application/problem+json"]) }
        do {
            _ = try await client(token: nil).login(username: "x", password: "y")
            XCTFail("expected error")
        } catch let e as OTTError {
            XCTAssertEqual(e.code, .unauthenticated)
            XCTAssertTrue(e.requiresLogin)
        } catch { XCTFail("\(error)") }
    }

    func testTagFilteredClipListSendsTagAndBearerAndDecodes() async throws {
        StubURLProtocol.reset { _ in .init(fixture: "clips-list-tag-news") }
        let list = try await client().clips(tag: "news", page: 1, results: 25)
        XCTAssertEqual(list.data.map(\.id), [812])
        XCTAssertEqual(list.data[0].tags, [3, 9])
        XCTAssertEqual(list.meta.total, 1)
        let req = try XCTUnwrap(StubURLProtocol.requests.first)
        XCTAssertEqual(req.url?.path, "/clips")
        XCTAssertEqual(query(req).first { $0.name == "tag" }?.value, "news")
        XCTAssertEqual(req.value(forHTTPHeaderField: "Authorization"), "Bearer PLACEHOLDER-viewer-token")
    }

    func testMultiTagFilterUsesTagsArrayAndMatch() async throws {
        StubURLProtocol.reset { _ in .init(fixture: "clips-list") }
        _ = try await client().clips(tags: ["3", "9"], tagMatch: .any)
        let items = query(try XCTUnwrap(StubURLProtocol.requests.first))
        XCTAssertEqual(items.filter { $0.name == "tags[]" }.compactMap(\.value), ["3", "9"])
        XCTAssertEqual(items.first { $0.name == "tag_match" }?.value, "any")
    }

    func testStreamDetailExposesPlaybackURL() async throws {
        StubURLProtocol.reset { _ in .init(fixture: "stream-detail") }
        let stream = try await client().stream(name: "demo-fountain")
        XCTAssertEqual(StubURLProtocol.requests.first?.url?.path, "/streams/demo-fountain")
        XCTAssertEqual(stream.urls.hls, "https://media.example.com/demo-fountain/index.m3u8")
        XCTAssertNil(stream.urls.dvr)
    }

    func testStreamStatusesSendNamesArrayAndDecode() async throws {
        StubURLProtocol.reset { _ in .init(fixture: "streams-status") }
        let statuses = try await client().streamStatuses(names: ["demo-fountain"])
        let req = try XCTUnwrap(StubURLProtocol.requests.first)
        XCTAssertEqual(req.url?.path, "/streams/status")
        XCTAssertEqual(query(req).filter { $0.name == "names[]" }.compactMap(\.value), ["demo-fountain"])
        XCTAssertEqual(statuses.count, 2)
    }

    func testClipSearchUsesSearchParameter() async throws {
        StubURLProtocol.reset { _ in .init(fixture: "clips-list") }
        _ = try await client().clips(search: "goal")
        XCTAssertEqual(query(try XCTUnwrap(StubURLProtocol.requests.first)).first { $0.name == "search" }?.value, "goal")
    }

    func testPlayerConfigDecodes() async throws {
        StubURLProtocol.reset { _ in .init(fixture: "player-config") }
        let doc = try await client().playerConfig()
        XCTAssertEqual(StubURLProtocol.requests.first?.url?.path, "/player-config")
        XCTAssertEqual(doc.player.name, "Lobby display")
    }

    func testClipMediaParsesSignedURLs() async throws {
        StubURLProtocol.reset { _ in .init(fixture: "clip-media") }
        let media = try await client().clipMedia(id: 812)
        XCTAssertEqual(StubURLProtocol.requests.first?.url?.path, "/clips/812/media")
        XCTAssertTrue(try XCTUnwrap(media.video).contains("clip-812.m3u8"))
        XCTAssertEqual(media.sprite?.columns, 6)
    }

    func testNon2xxMapsToStableCodes() async {
        for (fixture, status, code) in [("error-404", 404, OTTErrorCode.notFound), ("error-405", 405, .methodNotAllowed)] {
            StubURLProtocol.reset { _ in .init(status: status, fixture: fixture, headers: ["Content-Type": "application/problem+json"]) }
            do {
                _ = try await client().clip(id: 1)
                XCTFail("expected error")
            } catch let e as OTTError {
                XCTAssertEqual(e.code, code)
                XCTAssertEqual(e.status, status)
            } catch { XCTFail("\(error)") }
        }
    }

    func testNetworkFailureMapsToOffline() async {
        StubURLProtocol.reset { _ in .init(error: URLError(.notConnectedToInternet)) }
        do {
            _ = try await client().streams()
            XCTFail("expected error")
        } catch let e as OTTError {
            XCTAssertEqual(e.code, .offline)
            XCTAssertTrue(e.isRetryable)
        } catch { XCTFail("\(error)") }
    }

    func testServiceUnavailableIsRetriedThenSucceeds() async throws {
        var calls = 0
        StubURLProtocol.reset { _ in
            calls += 1
            if calls == 1 {
                return .init(status: 503, body: Data(#"{"type":"x","title":"Down","status":503,"code":"service_unavailable"}"#.utf8))
            }
            return .init(fixture: "streams-list")
        }
        let list = try await client(retries: 2).streams()
        XCTAssertEqual(calls, 2)
        XCTAssertFalse(list.data.isEmpty)
    }
}
