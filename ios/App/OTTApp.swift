import SwiftUI
import AVFoundation

@main
struct OTTApp: App {
    @StateObject private var model = AppModel()
    @StateObject private var connectivity = ConnectivityMonitor()

    init() {
        // .playback lets audio continue in PiP/background and ignores the silent switch.
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(model)
                .environmentObject(connectivity)
                .tint(Theme.accent)
                .preferredColorScheme(.dark)
        }
    }
}

struct RootView: View {
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var connectivity: ConnectivityMonitor

    var body: some View {
        ZStack(alignment: .top) {
            Theme.background.ignoresSafeArea()
            if model.isSignedIn {
                MainTabs()
            } else {
                LoginView()
            }
            if !connectivity.isOnline {
                Text("You are offline")
                    .font(.footnote.bold())
                    .padding(.horizontal, 12).padding(.vertical, 6)
                    .background(Color.orange, in: Capsule())
                    .foregroundColor(.black)
                    .padding(.top, 4)
                    .accessibilityIdentifier("offline-banner")
            }
        }
    }
}

struct MainTabs: View {
    var body: some View {
        TabView {
            HomeView()
                .tabItem { Label("Home", systemImage: "house") }
            if BrandConfig.Features.search {
                SearchView()
                    .tabItem { Label("Search", systemImage: "magnifyingglass") }
            }
            SettingsView()
                .tabItem { Label("Settings", systemImage: "gearshape") }
        }
    }
}
