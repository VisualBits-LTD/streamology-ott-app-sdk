import SwiftUI

struct LoginView: View {
    @EnvironmentObject private var app: AppModel
    @State private var username = ""
    @State private var password = ""
    @State private var busy = false
    @State private var error: UserFacingError?

    var body: some View {
        VStack(spacing: 32) {
            Text(BrandConfig.appName).font(.largeTitle.bold()).foregroundStyle(Color(hex: BrandConfig.primaryColorHex))
            TextField("Username", text: $username).textContentType(.username)
            SecureField("Password", text: $password).textContentType(.password)
            if let error { Text("\(error.title): \(error.message)").foregroundStyle(.red) }
            Button(busy ? "Signing in…" : "Sign In") {
                Task { await signIn() }
            }
            .disabled(busy || username.isEmpty || password.isEmpty)
        }
        .frame(maxWidth: 800)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private func signIn() async {
        busy = true
        defer { busy = false }
        do {
            try await app.signIn(username: username, password: password)
            error = nil
        } catch let e {
            error = UserFacingError(e)
        }
    }
}
