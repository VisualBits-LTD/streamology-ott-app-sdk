import SwiftUI

struct SettingsView: View {
    @EnvironmentObject private var app: AppModel

    var body: some View {
        NavigationStack {
            List {
                LabeledContent("App", value: BrandConfig.appName)
                LabeledContent("Version", value: BrandConfig.version)
                LabeledContent("Server", value: URL(string: BrandConfig.proxyBaseURL)?.host ?? BrandConfig.proxyBaseURL)
                if let support = BrandConfig.supportURL { LabeledContent("Support", value: support) }
                if BrandConfig.diagnostics { LabeledContent("Bundle ID", value: BrandConfig.appId) }
                Button("Sign Out", role: .destructive) { app.signOut() }
            }
            .navigationTitle("Settings")
        }
    }
}
