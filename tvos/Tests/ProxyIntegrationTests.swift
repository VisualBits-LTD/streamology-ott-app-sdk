import XCTest
import StreamologyAPI
@testable import StreamologyTV

/// Integration tests: the template talks correctly to the proxy/API contract, using the shared
/// fixtures. No UI or app-function tests. Extend this file the same way for your own app.
final class ProxyIntegrationTests: XCTestCase {
    private let base = URL(string: "https://proxy.example.com")!
    private var token: String? = "PLACEHOLDER-viewer-token"

    override func setUp() {
        super.setUp()
        MockProxy.reset()
        token = "PLACEHOLDER-viewer-token"
    }

    private func makeClient(maxRetries: Int = 0) -> StreamologyClient {
        StreamologyClient(
            baseURL: base, timeout: 5, maxRetries: maxRetries,
            sessionConfiguration: MockProxy.configuration,
            tokenProvider: { [unowned self] in self.token }
        )
    }

    // MARK: Config

    func testBrandConfigLoadsHTTPSProxy() throws {
        XCTAssertFalse(BrandConfig.appName.isEmpty)
        let url = try XCTUnwrap(URL(string: BrandConfig.proxyBaseURL))
        XCTAssertEqual(url.scheme, "https")
        XCTAssertTrue(BrandConfig.primaryColorHex.hasPrefix("#"))
    }

    // MARK: Auth

    func testLoginPostsCredentialsAndReturnsViewerToken() async throws {
        MockProxy.routes["POST /auth/login"] = .init(status: 200, fixture: "auth-login")
        let result = try await makeClient().login(username: "viewer", password: "pw")
        XCTAssertEqual(result.token, "PLACEHOLDER-viewer-token")
        XCTAssertEqual(result.expiresIn, 3600)
        let sent = try XCTUnwrap(MockProxy.requests.first)
        XCTAssertEqual(sent.httpMethod, "POST")
        let body = try JSONSerialization.jsonObject(with: try XCTUnwrap(sent.httpBody)) as? [String: String]
        XCTAssertEqual(body, ["username": "viewer", "password": "pw"])
    }

    func testBearerTokenIsSentOnProtectedCalls() async throws {
        MockProxy.routes["GET /streams"] = .init(status: 200, fixture: "streams-list")
        _ = try await makeClient().listStreams()
        XCTAssertEqual(MockProxy.requests.first?.value(forHTTPHeaderField: "Authorization"), "Bearer PLACEHOLDER-viewer-token")
    }

    func testBadLoginMapsToUnauthenticated() async {
        MockProxy.routes["POST /auth/login"] = .init(status: 401, fixture: "error-401", contentType: "application/problem+json")
        do {
            _ = try await makeClient().login(username: "x", password: "y")
            XCTFail("expected failure")
        } catch let StreamologyError.api(e) {
            XCTAssertEqual(e.code, .unauthenticated)
            XCTAssertEqual(e.status, 401)
        } catch { XCTFail("wrong error \(error)") }
    }

    // MARK: Contract reads

    func testTagFilteredClipList() async throws {
        MockProxy.routes["GET /clips"] = .init(status: 200, fixture: "clips-list-tag-news")
        let page = try await makeClient().listClips(tag: "news")
        let query = URLComponents(url: try XCTUnwrap(MockProxy.requests.first?.url), resolvingAgainstBaseURL: false)?.queryItems
        XCTAssertEqual(query?.first { $0.name == "tag" }?.value, "news")
        XCTAssertEqual(page.items.map(\.id), [812])
        XCTAssertEqual(page.items.first?.stream?.name, "demo-fountain")
        XCTAssertEqual(page.items.first?.tags, [3, 9])
        XCTAssertEqual(page.pagination.total, 1)
    }

    func testStreamDetailParsesPlaybackURLs() async throws {
        MockProxy.routes["GET /streams/demo-fountain"] = .init(status: 200, fixture: "stream-detail")
        let stream = try await makeClient().stream(name: "demo-fountain")
        XCTAssertEqual(stream.playbackURL?.absoluteString, "https://media.example.com/demo-fountain/index.ll.m3u8")
        XCTAssertEqual(stream.urls.hls?.lastPathComponent, "index.m3u8")
        XCTAssertNil(stream.urls.dvr)
        XCTAssertFalse(stream.isOffline)
    }

    func testStreamStatusesSendNamesAndDecode() async throws {
        MockProxy.routes["GET /streams/status"] = .init(status: 200, fixture: "streams-status")
        let statuses = try await makeClient().streamStatuses(names: ["demo-fountain", "demo-harbor"])
        let query = URLComponents(url: try XCTUnwrap(MockProxy.requests.first?.url), resolvingAgainstBaseURL: false)?.queryItems
        XCTAssertEqual(query?.filter { $0.name == "names[]" }.compactMap(\.value), ["demo-fountain", "demo-harbor"])
        XCTAssertEqual(statuses.count, 2)
    }

    func testClipSearchUsesSearchParameter() async throws {
        MockProxy.routes["GET /clips"] = .init(status: 200, fixture: "clips-list")
        _ = try await makeClient().listClips(search: "goal")
        let query = URLComponents(url: try XCTUnwrap(MockProxy.requests.first?.url), resolvingAgainstBaseURL: false)?.queryItems
        XCTAssertEqual(query?.first { $0.name == "search" }?.value, "goal")
    }

    func testPlayerConfigDecodes() async throws {
        MockProxy.routes["GET /player-config"] = .init(status: 200, fixture: "player-config")
        let config = try await makeClient().playerConfig()
        XCTAssertEqual(config.player.name, "Lobby display")
    }

    func testClipMediaParsesSignedURLs() async throws {
        MockProxy.routes["GET /clips/812/media"] = .init(status: 200, fixture: "clip-media")
        let media = try await makeClient().clipMedia(id: 812)
        XCTAssertEqual(media.video?.pathExtension, "m3u8")
        XCTAssertEqual(media.thumbnail?.pathExtension, "jpg")
    }

    // MARK: Errors

    func testNon2xxMapsToStableApiErrorCodes() async {
        let cases: [(Int, String, ApiErrorCode)] = [(404, "error-404", .notFound), (405, "error-405", .methodNotAllowed)]
        for (status, fixture, code) in cases {
            MockProxy.reset()
            MockProxy.routes["GET /clips/812"] = .init(status: status, fixture: fixture, contentType: "application/problem+json")
            do {
                _ = try await makeClient().clip(id: 812)
                XCTFail("expected failure")
            } catch let StreamologyError.api(e) {
                XCTAssertEqual(e.code, code)
                XCTAssertEqual(e.status, status)
            } catch { XCTFail("wrong error \(error)") }
        }
    }

    func testNetworkFailureIsNetworkErrorAndOfflineIsDistinct() async {
        MockProxy.failure = URLError(.notConnectedToInternet)
        do {
            _ = try await makeClient().listStreams()
            XCTFail("expected failure")
        } catch let StreamologyError.network(e) {
            XCTAssertTrue(e.isOffline)
        } catch { XCTFail("wrong error \(error)") }
    }

    func testContractMismatchIsResponseValidationError() async {
        MockProxy.routes["GET /clips/812"] = .init(status: 200, fixture: "streams-list")
        do {
            _ = try await makeClient().clip(id: 812)
            XCTFail("expected failure")
        } catch StreamologyError.responseValidation {
        } catch { XCTFail("wrong error \(error)") }
    }
}
