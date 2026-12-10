import SwiftUI
import OTTKit

enum Route: Hashable {
    case clip(OTTClip)
    case stream(OTTStream)
    case tag(Int)
}

struct Rail: Identifiable {
    let id: String
    let title: String
    let tag: Int?
    let clips: [OTTClip]
}

struct HomeContent {
    var streams: [OTTStream] = []
    var rails: [Rail] = []
}

@MainActor
final class HomeViewModel: ObservableObject {
    @Published var state: LoadState<HomeContent> = .idle

    private static func fetchStreams(_ client: OTTClient) async throws -> [OTTStream] {
        guard BrandConfig.Features.liveStreams else { return [] }
        return try await client.streams(results: 30).data
    }

    private static func fetchClips(_ client: OTTClient) async throws -> [OTTClip] {
        guard BrandConfig.Features.clips else { return [] }
        return try await client.clips(results: 60).data
    }

    /// Rails come from clip tags (the organizer in v2). The contract exposes tag ids on clips but no
    /// tag-name endpoint, so rails are titled by tag id and sorted by how many recent clips carry them.
    func load(client: OTTClient, app: AppModel) async {
        state = .loading
        do {
            async let streams = Self.fetchStreams(client)
            async let clips = Self.fetchClips(client)
            let (s, c) = try await (streams, clips)
            var rails: [Rail] = []
            if BrandConfig.Features.clips, !c.isEmpty { rails.append(Rail(id: "recent", title: "Latest clips", tag: nil, clips: Array(c.prefix(15)))) }
            if BrandConfig.Features.mediaFiles {
                // Imported media files are clips without a stream.
                let media = c.filter { $0.stream == nil }
                if !media.isEmpty { rails.append(Rail(id: "media", title: "Media files", tag: nil, clips: media)) }
            }
            if BrandConfig.Features.tagRails {
                let grouped = Dictionary(grouping: c.flatMap { clip in clip.tags.map { ($0, clip) } }, by: { $0.0 })
                let tagRails = grouped.sorted { $0.value.count > $1.value.count }.prefix(8).map { entry in
                    Rail(id: "tag-\(entry.key)", title: "Tag \(entry.key)", tag: entry.key, clips: entry.value.map { $0.1 })
                }
                rails.append(contentsOf: tagRails)
            }
            state = .loaded(HomeContent(streams: s, rails: rails))
        } catch {
            let e = error.asOTTError
            app.handle(e)
            state = .failed(e)
        }
    }
}

struct HomeView: View {
    @EnvironmentObject private var app: AppModel
    @StateObject private var vm = HomeViewModel()

    var body: some View {
        NavigationStack {
            ScrollView {
                LoadStateView(state: vm.state, retry: reload) { content in
                    LazyVStack(alignment: .leading, spacing: 24) {
                        if BrandConfig.Features.liveStreams {
                            StreamRail(streams: content.streams)
                        }
                        ForEach(content.rails) { rail in
                            ClipRail(rail: rail)
                        }
                        if content.streams.isEmpty && content.rails.isEmpty {
                            EmptyStateView(title: "Nothing to watch yet.")
                        }
                    }
                    .padding(.vertical)
                }
            }
            .refreshable { await vm.load(client: app.client, app: app) }
            .navigationTitle(BrandConfig.appName)
            .navigationDestination(for: Route.self) { RouteView(route: $0) }
        }
        .task { if case .idle = vm.state { await vm.load(client: app.client, app: app) } }
    }

    private func reload() { Task { await vm.load(client: app.client, app: app) } }
}

struct RouteView: View {
    let route: Route
    var body: some View {
        switch route {
        case .clip(let clip): ClipDetailView(clip: clip)
        case .stream(let stream): StreamDetailView(stream: stream)
        case .tag(let id): TagClipsView(tag: id)
        }
    }
}

struct StreamRail: View {
    let streams: [OTTStream]
    var body: some View {
        if !streams.isEmpty {
            VStack(alignment: .leading) {
                Text("Live streams").font(.title3.bold()).padding(.horizontal)
                ScrollView(.horizontal, showsIndicators: false) {
                    LazyHStack(spacing: 12) {
                        ForEach(streams.filter { $0.enabled }, id: \.name) { stream in
                            NavigationLink(value: Route.stream(stream)) {
                                CardView(title: stream.title, subtitle: stream.region ?? "Live", icon: "dot.radiowaves.left.and.right")
                            }.buttonStyle(.plain)
                        }
                    }.padding(.horizontal)
                }
            }
        }
    }
}

struct ClipRail: View {
    let rail: Rail
    var body: some View {
        VStack(alignment: .leading) {
            HStack {
                Text(rail.title).font(.title3.bold())
                Spacer()
                if let tag = rail.tag {
                    NavigationLink("See all", value: Route.tag(tag))
                }
            }.padding(.horizontal)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(spacing: 12) {
                    ForEach(rail.clips, id: \.id) { clip in
                        NavigationLink(value: Route.clip(clip)) {
                            CardView(title: clip.name, subtitle: Format.duration(clip.duration), icon: "play.rectangle")
                        }.buttonStyle(.plain)
                    }
                }.padding(.horizontal)
            }
        }
    }
}

struct CardView: View {
    let title: String
    let subtitle: String
    let icon: String
    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            ZStack {
                Rectangle().fill(Theme.primary.opacity(0.3))
                Image(systemName: icon).font(.title).foregroundColor(Theme.accent)
            }
            .frame(width: 200, height: 112)
            .clipShape(RoundedRectangle(cornerRadius: 8))
            Text(title).font(.subheadline.bold()).lineLimit(1)
            Text(subtitle).font(.caption).foregroundColor(.secondary).lineLimit(1)
        }
        .frame(width: 200, alignment: .leading)
    }
}
