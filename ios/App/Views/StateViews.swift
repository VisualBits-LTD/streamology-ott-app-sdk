import SwiftUI
import OTTKit

struct ErrorStateView: View {
    let error: OTTError
    var retry: (() -> Void)?

    private var icon: String {
        switch error.code {
        case .offline, .timeout: return "wifi.slash"
        case .unauthenticated, .forbidden: return "lock"
        case .notFound: return "questionmark.folder"
        default: return "exclamationmark.triangle"
        }
    }

    var body: some View {
        VStack(spacing: 12) {
            Image(systemName: icon).font(.largeTitle).foregroundColor(Theme.accent)
            Text(error.message).multilineTextAlignment(.center)
            if let retry, error.isRetryable || error.code == .unknown {
                Button("Try again", action: retry).buttonStyle(.borderedProminent)
            }
        }
        .padding(24)
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .combine)
    }
}

struct EmptyStateView: View {
    let title: String
    var body: some View {
        Text(title).foregroundColor(.secondary).frame(maxWidth: .infinity).padding(24)
    }
}

/// Renders the common loading / error / content states.
struct LoadStateView<Value, Content: View>: View {
    let state: LoadState<Value>
    var retry: () -> Void
    @ViewBuilder var content: (Value) -> Content

    var body: some View {
        switch state {
        case .idle, .loading: ProgressView().frame(maxWidth: .infinity).padding(40)
        case .failed(let error): ErrorStateView(error: error, retry: retry)
        case .loaded(let value): content(value)
        }
    }
}

enum Format {
    static func duration(_ seconds: Int) -> String {
        let h = seconds / 3600, m = (seconds % 3600) / 60, s = seconds % 60
        return h > 0 ? String(format: "%ld:%02ld:%02ld", h, m, s) : String(format: "%ld:%02ld", m, s)
    }
}

struct TagChips: View {
    let tags: [Int]
    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack {
                ForEach(tags, id: \.self) { id in
                    Text("Tag \(id)").font(.caption)
                        .padding(.horizontal, 10).padding(.vertical, 4)
                        .background(Theme.primary.opacity(0.35), in: Capsule())
                }
            }
        }
    }
}
