import SwiftUI
import OTTKit

struct LoginView: View {
    @EnvironmentObject private var model: AppModel
    @State private var username = ""
    @State private var password = ""
    @State private var busy = false
    @State private var error: OTTError?

    var body: some View {
        VStack(spacing: 16) {
            Spacer()
            if UIImage(named: "Logo") != nil {
                Image("Logo").resizable().scaledToFit().frame(height: 72)
            }
            Text(BrandConfig.appName).font(.title.bold())
            TextField("Username", text: $username)
                .textContentType(.username)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .textFieldStyle(.roundedBorder)
            SecureField("Password", text: $password)
                .textContentType(.password)
                .textFieldStyle(.roundedBorder)
                .onSubmit(signIn)
            if let error { ErrorStateView(error: error, retry: nil) }
            Button(action: signIn) {
                if busy { ProgressView() } else { Text("Sign in").frame(maxWidth: .infinity) }
            }
            .buttonStyle(.borderedProminent)
            .tint(Theme.primary)
            .disabled(busy || username.isEmpty || password.isEmpty)
            Spacer()
        }
        .padding(24)
        .frame(maxWidth: 420)
    }

    private func signIn() {
        busy = true
        error = nil
        Task {
            do { try await model.signIn(username: username, password: password) }
            catch { self.error = error.asOTTError }
            busy = false
        }
    }
}
