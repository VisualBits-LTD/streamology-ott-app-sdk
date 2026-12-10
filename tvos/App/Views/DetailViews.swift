import SwiftUI
import StreamologyAPI

struct StreamDetailView: View {
    let stream: LiveStream
    @State private var playing: URL?

    var body: some View {
        // The list may hold a stale copy; detail refreshes it and carries the public playback URLs.
        LoadView(load: { try await app.client.stream(name: stream.name) }) { s in
            VStack(spacing: 32) {
                Text(s.title).font(.largeTitle.bold())
                if s.isOffline {
                    Label("This stream is offline right now.", systemImage: "antenna.radiowaves.left.and.right.slash")
                        .foregroundStyle(.secondary)
                } else if let url = s.playbackURL {
                    Button("Watch Live") { playing = url }
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
        .fullScreenCover(item: $playing) { PlayerScreen(url: $0) }
    }

    @EnvironmentObject private var app: AppModel
}

struct ClipDetailView: View {
    let clip: Clip
    @EnvironmentObject private var app: AppModel
    @State private var playing: URL?
    @State private var error: UserFacingError?

    var body: some View {
        LoadView(load: { try await app.client.clip(id: clip.id) }) { c in
            VStack(alignment: .leading, spacing: 24) {
                Text(c.name).font(.largeTitle.bold())
                Text(formatDuration(c.duration)).foregroundStyle(.secondary)
                if let d = c.description { Text(d) }
                if c.status != "completed" {
                    Label("This clip isn't ready to play (\(c.status)).", systemImage: "hourglass")
                } else {
                    Button("Play") { Task { await play(c) } }
                }
                if let error { Text("\(error.title): \(error.message)").foregroundStyle(.red) }
            }
            .padding(80)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        }
        .fullScreenCover(item: $playing) { PlayerScreen(url: $0) }
    }

    /// Signed media URLs expire, so they are fetched at play time, never cached.
    private func play(_ c: Clip) async {
        do {
            let media = try await app.client.clipMedia(id: c.id)
            guard let url = media.video else { throw StreamologyError.responseValidation(.init(underlying: "no video URL")) }
            error = nil
            playing = url
        } catch let e {
            app.handle(e)
            error = UserFacingError(e)
        }
    }
}

extension URL: @retroactive Identifiable {
    public var id: String { absoluteString }
}
