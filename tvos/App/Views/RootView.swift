import SwiftUI
import StreamologyAPI

struct RootView: View {
    var body: some View {
        TabView {
            HomeView().tabItem { Label("Home", systemImage: "house") }
            if BrandConfig.Features.search {
                SearchView().tabItem { Label("Search", systemImage: "magnifyingglass") }
            }
            SettingsView().tabItem { Label("Settings", systemImage: "gearshape") }
        }
    }
}

extension View {
    /// Shared destinations so any rail or result list can push stream or clip detail.
    func detailDestinations() -> some View {
        navigationDestination(for: LiveStream.self) { StreamDetailView(stream: $0) }
            .navigationDestination(for: Clip.self) { ClipDetailView(clip: $0) }
    }
}
