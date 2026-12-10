import SwiftUI
import OTTKit

struct ClipDetailView: View {
    let clip: OTTClip
    @EnvironmentObject private var app: AppModel
    @State private var media: LoadState<OTTClipMedia> = .idle

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                playerArea
                Text(clip.name).font(.title2.bold())
                Text(Format.duration(clip.duration)).foregroundColor(.secondary)
                if let d = clip.description, !d.isEmpty { Text(d) }
                if !clip.tags.isEmpty { TagChips(tags: clip.tags) }
                if let stream = clip.stream { Text("From \(stream.title)").font(.footnote).foregroundColor(.secondary) }
            }
            .padding()
        }
        .navigationBarTitleDisplayMode(.inline)
    }

    @ViewBuilder private var playerArea: some View {
        if clip.status != .completed {
            ErrorStateView(error: OTTError(code: .unknown, message: "This clip is \(clip.status.rawValue) and cannot be played yet."), retry: nil)
        } else {
            switch media {
            case .idle:
                Button { Task { await loadMedia() } } label: {
                    Label("Play", systemImage: "play.fill").frame(maxWidth: .infinity)
                }.buttonStyle(.borderedProminent).tint(Theme.primary)
            case .loading:
                ProgressView().frame(maxWidth: .infinity, minHeight: 200)
            case .failed(let error):
                ErrorStateView(error: error) { Task { await loadMedia() } }
            case .loaded(let m):
                if let url = m.video.flatMap(URL.init(string:)) {
                    PlayerScreen(url: url) { Task { await loadMedia() } }
                } else {
                    ErrorStateView(error: OTTError(code: .notFound, message: "No playable media for this clip."), retry: nil)
                }
            }
        }
    }

    /// Media URLs are signed and expiring, so they are fetched on demand and refetched on retry.
    private func loadMedia() async {
        media = .loading
        do { media = .loaded(try await app.client.clipMedia(id: clip.id)) }
        catch {
            let e = error.asOTTError
            app.handle(e)
            media = .failed(e)
        }
    }
}

struct StreamDetailView: View {
    let stream: OTTStream
    @EnvironmentObject private var app: AppModel
    @State private var detail: LoadState<OTTStream> = .idle
    @State private var playing = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                LoadStateView(state: detail, retry: { Task { await load() } }) { s in
                    VStack(alignment: .leading, spacing: 12) {
                        if let url = playbackURL(s) {
                            if playing {
                                PlayerScreen(url: url) { playing = false; Task { await load() } }
                            } else {
                                Button { playing = true } label: {
                                    Label("Watch live", systemImage: "play.fill").frame(maxWidth: .infinity)
                                }.buttonStyle(.borderedProminent).tint(Theme.primary)
                            }
                        } else {
                            ErrorStateView(error: OTTError(code: .notFound, message: "This stream has no public playback URL."), retry: nil)
                        }
                        Text(s.title).font(.title2.bold())
                        if let region = s.region { Text(region).foregroundColor(.secondary) }
                        // v2 has no live-status field; availability is only known when playback is attempted.
                        if !s.enabled { Text("This stream is currently disabled.").foregroundColor(.orange) }
                    }
                }
            }
            .padding()
        }
        .navigationBarTitleDisplayMode(.inline)
        .task { if case .idle = detail { await load() } }
    }

    private func playbackURL(_ s: OTTStream) -> URL? {
        (s.urls?.hls ?? s.urls?.hlsLowLatency).flatMap(URL.init(string:))
    }

    private func load() async {
        detail = .loading
        do { detail = .loaded(try await app.client.stream(name: stream.name)) }
        catch {
            let e = error.asOTTError
            app.handle(e)
            detail = .failed(e)
        }
    }
}
