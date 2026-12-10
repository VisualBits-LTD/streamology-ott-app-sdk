import SwiftUI
import StreamologyAPI

struct HomeContent {
    let streams: [LiveStream]
    let clips: [Clip]

    /// Tag rails: the API exposes tag ids only (no tag-name endpoint), so rails are grouped from
    /// clip tags and titled by id. Replace titles when Streamology publishes a tags endpoint.
    var tagRails: [(tag: Int, clips: [Clip])] {
        Dictionary(grouping: clips.flatMap { clip in clip.tags.map { ($0, clip) } }, by: \.0)
            .map { (tag: $0.key, clips: $0.value.map(\.1)) }
            .sorted { $0.tag < $1.tag }
    }
}

struct HomeView: View {
    @EnvironmentObject private var app: AppModel

    var body: some View {
        NavigationStack {
            LoadView(load: load) { content in
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 32) {
                        if BrandConfig.Features.liveStreams, !content.streams.isEmpty {
                            Rail(title: "Live", items: content.streams) {
                                PosterCard(title: $0.title, subtitle: $0.isOffline ? "Offline" : "Live", imageURL: nil)
                            }
                        }
                        if BrandConfig.Features.clips, !content.clips.isEmpty {
                            Rail(title: "Latest clips", items: content.clips.filter { !$0.isMediaFile }) { clipCard($0) }
                        }
                        if BrandConfig.Features.mediaFiles {
                            let files = content.clips.filter(\.isMediaFile)
                            if !files.isEmpty { Rail(title: "Media files", items: files) { clipCard($0) } }
                        }
                        if BrandConfig.Features.tagRails {
                            ForEach(content.tagRails, id: \.tag) { rail in
                                Rail(title: "Tag \(rail.tag)", items: rail.clips) { clipCard($0) }
                            }
                        }
                        if content.streams.isEmpty && content.clips.isEmpty {
                            Text("Nothing to watch yet.").foregroundStyle(.secondary).padding(48)
                        }
                    }
                }
            }
            .detailDestinations()
        }
    }

    private func clipCard(_ clip: Clip) -> some View {
        PosterCard(title: clip.name, subtitle: formatDuration(clip.duration), imageURL: clip.media?.thumbnail)
    }

    private func load() async throws -> HomeContent {
        async let streams: [LiveStream] = BrandConfig.Features.liveStreams ? app.client.listStreams(results: 50).items : []
        async let clips: [Clip] = (BrandConfig.Features.clips || BrandConfig.Features.mediaFiles)
            ? app.client.listClips(results: 50, includeMedia: true).items : []
        return try await HomeContent(streams: streams, clips: clips)
    }
}
