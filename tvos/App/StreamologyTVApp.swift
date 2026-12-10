import SwiftUI

@main
struct StreamologyTVApp: App {
    @StateObject private var model = AppModel()

    var body: some Scene {
        WindowGroup {
            Group {
                if model.isSignedIn {
                    RootView()
                } else {
                    LoginView()
                }
            }
            .environmentObject(model)
            .tint(Color(hex: BrandConfig.accentColorHex))
            .background(Color(hex: BrandConfig.backgroundColorHex).ignoresSafeArea())
        }
    }
}
