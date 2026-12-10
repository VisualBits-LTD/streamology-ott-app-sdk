import SwiftUI
import StreamologyAPI

struct ErrorStateView: View {
    let error: UserFacingError
    var retry: (() -> Void)?

    var body: some View {
        VStack(spacing: 24) {
            Image(systemName: error.symbol).font(.system(size: 80))
            Text(error.title).font(.title2.bold())
            Text(error.message).foregroundStyle(.secondary)
            if let retry {
                Button("Try Again", action: retry)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

/// Drives a loadable screen: loading spinner, error with retry, or content.
struct LoadView<Value, Content: View>: View {
    @EnvironmentObject private var app: AppModel
    let load: () async throws -> Value
    @ViewBuilder let content: (Value) -> Content
    @State private var state: LoadState<Value> = .loading

    var body: some View {
        Group {
            switch state {
            case .loading: ProgressView()
            case .failed(let e): ErrorStateView(error: e) { Task { await reload() } }
            case .loaded(let v): content(v)
            }
        }
        .task { await reload() }
    }

    private func reload() async {
        state = .loading
        do { state = .loaded(try await load()) } catch {
            app.handle(error)
            state = .failed(UserFacingError(error))
        }
    }
}

/// A horizontally scrolling rail. Each rail is its own focus section so the Siri Remote
/// moves between rails vertically and within a rail horizontally.
struct Rail<Item: Identifiable & Hashable, Card: View>: View {
    let title: String
    let items: [Item]
    @ViewBuilder let card: (Item) -> Card

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text(title).font(.title3.bold()).padding(.leading, 48)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(spacing: 40) {
                    ForEach(items) { item in
                        NavigationLink(value: item) { card(item) }
                            .buttonStyle(.card)
                    }
                }
                .padding(.horizontal, 48)
                .padding(.vertical, 24)
            }
        }
        .focusSection()
    }
}

struct PosterCard: View {
    let title: String
    let subtitle: String?
    let imageURL: URL?

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            AsyncImage(url: imageURL) { image in
                image.resizable().aspectRatio(16 / 9, contentMode: .fill)
            } placeholder: {
                Rectangle().fill(.quaternary).overlay(Image(systemName: "play.rectangle").font(.largeTitle))
            }
            .frame(width: 400, height: 225)
            .clipped()
            Text(title).font(.callout.bold()).lineLimit(1)
            if let subtitle { Text(subtitle).font(.caption).foregroundStyle(.secondary).lineLimit(1) }
        }
        .frame(width: 400)
    }
}

func formatDuration(_ seconds: Int) -> String {
    let h = seconds / 3600, m = (seconds % 3600) / 60, s = seconds % 60
    return h > 0 ? String(format: "%d:%02d:%02d", h, m, s) : String(format: "%d:%02d", m, s)
}
