import SwiftUI
import StreamologyAPI

struct SearchView: View {
    @EnvironmentObject private var app: AppModel
    @State private var text = ""
    @State private var streams: [LiveStream] = []
    @State private var clips: [Clip] = []
    @State private var error: UserFacingError?

    var body: some View {
        NavigationStack {
            ScrollView {
                if let error {
                    ErrorStateView(error: error) { Task { await search() } }
                } else {
                    LazyVStack(alignment: .leading, spacing: 32) {
                        if !streams.isEmpty {
                            Rail(title: "Live", items: streams) { PosterCard(title: $0.title, subtitle: nil, imageURL: nil) }
                        }
                        if !clips.isEmpty {
                            Rail(title: "Clips", items: clips) {
                                PosterCard(title: $0.name, subtitle: formatDuration($0.duration), imageURL: $0.media?.thumbnail)
                            }
                        }
                    }
                }
            }
            .searchable(text: $text)
            .task(id: text) { await search() }
            .detailDestinations()
        }
    }

    private func search() async {
        let q = text.trimmingCharacters(in: .whitespaces)
        guard !q.isEmpty else { streams = []; clips = []; error = nil; return }
        do {
            // Debounce: task(id:) cancels the previous search when the text changes.
            try await Task.sleep(nanoseconds: 400_000_000)
            async let s: [LiveStream] = BrandConfig.Features.liveStreams ? app.client.listStreams(search: q).items : []
            async let c: [Clip] = app.client.listClips(search: q, includeMedia: true).items
            (streams, clips) = try await (s, c)
            error = nil
        } catch is CancellationError {
            return
        } catch let e {
            app.handle(e)
            error = UserFacingError(e)
        }
    }
}
