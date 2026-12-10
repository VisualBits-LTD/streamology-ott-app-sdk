import SwiftUI

struct SettingsView: View {
    @EnvironmentObject private var app: AppModel
    @EnvironmentObject private var connectivity: ConnectivityMonitor
    @State private var confirmSignOut = false

    var body: some View {
        NavigationStack {
            Form {
                Section("Account") {
                    Button("Sign out", role: .destructive) { confirmSignOut = true }
                }
                Section("About") {
                    LabeledContent("App", value: BrandConfig.appName)
                    LabeledContent("Version", value: Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "")
                    if let url = BrandConfig.supportURL { Link("Support", destination: url) }
                }
                if BrandConfig.diagnostics {
                    Section("Diagnostics") {
                        LabeledContent("Server", value: BrandConfig.proxyBaseURL.host ?? "")
                        LabeledContent("Network", value: connectivity.isOnline ? "Online" : "Offline")
                        LabeledContent("Timeout", value: "\(Int(BrandConfig.timeoutSeconds)) s")
                    }
                }
            }
            .navigationTitle("Settings")
            .confirmationDialog("Sign out of \(BrandConfig.appName)?", isPresented: $confirmSignOut, titleVisibility: .visible) {
                Button("Sign out", role: .destructive) { app.signOut() }
            }
        }
    }
}
