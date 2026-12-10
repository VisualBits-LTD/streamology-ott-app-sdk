import Foundation
import Security
import StreamologyAPI

/// Viewer credential storage. The viewer token is the proxy's short-lived token, never the Console app token.
struct KeychainTokenStore: Sendable {
    private let service = BrandConfig.appId + ".viewer-token"

    private var query: [String: Any] {
        [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service]
    }

    var token: String? {
        var q = query
        q[kSecReturnData as String] = true
        q[kSecMatchLimit as String] = kSecMatchLimitOne
        var out: AnyObject?
        guard SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess, let data = out as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }

    func save(_ token: String) {
        SecItemDelete(query as CFDictionary)
        var q = query
        q[kSecValueData as String] = Data(token.utf8)
        SecItemAdd(q as CFDictionary, nil)
    }

    func clear() { SecItemDelete(query as CFDictionary) }
}

@MainActor
final class AppModel: ObservableObject {
    @Published private(set) var isSignedIn: Bool
    let client: StreamologyClient
    private let store = KeychainTokenStore()

    init() {
        isSignedIn = store.token != nil
        let store = self.store
        client = StreamologyClient(
            baseURL: URL(string: BrandConfig.proxyBaseURL)!,
            timeout: BrandConfig.timeoutSeconds,
            tokenProvider: { store.token }
        )
    }

    func signIn(username: String, password: String) async throws {
        let result = try await client.login(username: username, password: password)
        store.save(result.token)
        isSignedIn = true
    }

    func signOut() {
        store.clear()
        isSignedIn = false
    }

    /// Expired or revoked viewer tokens return to the login screen.
    func handle(_ error: Error) {
        if case .api(let e)? = error as? StreamologyError, e.code == .unauthenticated { signOut() }
    }
}
