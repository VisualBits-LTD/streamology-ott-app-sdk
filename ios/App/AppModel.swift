import Foundation
import Security
import OTTKit

/// Thread-safe token holder read by the API client on every request.
final class TokenBox: @unchecked Sendable {
    private let lock = NSLock()
    private var token: String?
    var value: String? {
        get { lock.lock(); defer { lock.unlock() }; return token }
        set { lock.lock(); token = newValue; lock.unlock() }
    }
}

/// Viewer token persistence. The token is a short-lived proxy credential, never the Console app token.
enum TokenStore {
    private static let service = "ott.viewer-token"

    static func load() -> String? {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne,
        ]
        var item: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &item) == errSecSuccess, let data = item as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }

    static func save(_ token: String?) {
        let base: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service]
        SecItemDelete(base as CFDictionary)
        guard let token else { return }
        var add = base
        add[kSecValueData as String] = Data(token.utf8)
        add[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        SecItemAdd(add as CFDictionary, nil)
    }
}

@MainActor
final class AppModel: ObservableObject {
    @Published private(set) var isSignedIn: Bool
    let client: OTTClient
    private let tokenBox: TokenBox

    init() {
        let box = TokenBox()
        let stored = TokenStore.load()
        box.value = stored
        tokenBox = box
        isSignedIn = stored != nil
        client = OTTClient(
            baseURL: BrandConfig.proxyBaseURL,
            timeout: BrandConfig.timeoutSeconds,
            tokenProvider: { box.value }
        )
    }

    func signIn(username: String, password: String) async throws {
        let result = try await client.login(username: username, password: password)
        tokenBox.value = result.token
        TokenStore.save(result.token)
        isSignedIn = true
    }

    func signOut() {
        tokenBox.value = nil
        TokenStore.save(nil)
        isSignedIn = false
    }

    /// Central place for errors from any screen: an expired/invalid token returns the viewer to login.
    func handle(_ error: OTTError) {
        if error.requiresLogin { signOut() }
    }
}

enum LoadState<Value> {
    case idle, loading
    case loaded(Value)
    case failed(OTTError)
}

extension Error {
    var asOTTError: OTTError {
        (self as? OTTError) ?? OTTError(code: .unknown, message: localizedDescription)
    }
}
