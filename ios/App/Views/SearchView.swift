import SwiftUI
import OTTKit

/// A paged clip list for a query/tag. Shared by search and tag "See all".
@MainActor
final class ClipListViewModel: ObservableObject {
    @Published var state: LoadState<[OTTClip]> = .idle
    @Published var streams: [OTTStream] = []
    @Published var canLoadMore = false
    private var page = 1
    private var lastPage = 1

    func load(client: OTTClient, app: AppModel, query: String, tag: String, reset: Bool = true) async {
        if reset { page = 1; state = .loading }
        do {
            let q = query.trimmingCharacters(in: .whitespaces)
            let t = tag.trimmingCharacters(in: .whitespaces)
            let list = try await client.clips(tag: t.isEmpty ? nil : t, search: q.isEmpty ? nil : q, page: page, results: 25)
            var items = list.data
            if !reset, case .loaded(let existing) = state { items = existing + items }
            state = .loaded(items)
            lastPage = list.meta.lastPage
            canLoadMore = page < lastPage
            if reset, !q.isEmpty, BrandConfig.Features.liveStreams {
                streams = (try? await client.streams(search: q, results: 10).data) ?? []
            } else if reset {
                streams = []
            }
        } catch is CancellationError {
            return
        } catch {
            let e = error.asOTTError
            app.handle(e)
            state = .failed(e)
        }
    }

    func loadMore(client: OTTClient, app: AppModel, query: String, tag: String) async {
        guard canLoadMore else { return }
        page += 1
        await load(client: client, app: app, query: query, tag: tag, reset: false)
    }
}

struct ClipRows: View {
    let clips: [OTTClip]
    var body: some View {
        ForEach(clips, id: \.id) { clip in
            NavigationLink(value: Route.clip(clip)) {
                VStack(alignment: .leading, spacing: 4) {
                    Text(clip.name).font(.headline)
                    Text(Format.duration(clip.duration)).font(.caption).foregroundColor(.secondary)
                    if !clip.tags.isEmpty { TagChips(tags: clip.tags) }
                }
            }
        }
    }
}

struct SearchView: View {
    @EnvironmentObject private var app: AppModel
    @StateObject private var vm = ClipListViewModel()
    @State private var query = ""
    @State private var tag = ""

    var body: some View {
        NavigationStack {
            List {
                Section {
                    TextField("Filter by tag (slug or name)", text: $tag)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                }
                switch vm.state {
                case .idle, .loading:
                    ProgressView().frame(maxWidth: .infinity)
                case .failed(let error):
                    ErrorStateView(error: error) { reload() }
                case .loaded(let clips):
                    if !vm.streams.isEmpty {
                        Section("Live streams") {
                            ForEach(vm.streams, id: \.name) { s in
                                NavigationLink(s.title, value: Route.stream(s))
                            }
                        }
                    }
                    Section("Clips") {
                        if clips.isEmpty { EmptyStateView(title: "No results.") }
                        ClipRows(clips: clips)
                        if vm.canLoadMore {
                            ProgressView().frame(maxWidth: .infinity)
                                .task { await vm.loadMore(client: app.client, app: app, query: query, tag: tag) }
                        }
                    }
                }
            }
            .navigationTitle("Search")
            .searchable(text: $query, prompt: "Search clips and streams")
            .navigationDestination(for: Route.self) { RouteView(route: $0) }
            // Re-runs (cancelling the previous run) when the text or tag changes; the sleep debounces typing.
            .task(id: "\(query)|\(tag)") {
                try? await Task.sleep(nanoseconds: 350_000_000)
                if Task.isCancelled { return }
                await vm.load(client: app.client, app: app, query: query, tag: tag)
            }
        }
    }

    private func reload() { Task { await vm.load(client: app.client, app: app, query: query, tag: tag) } }
}

struct TagClipsView: View {
    let tag: Int
    @EnvironmentObject private var app: AppModel
    @StateObject private var vm = ClipListViewModel()

    var body: some View {
        List {
            switch vm.state {
            case .idle, .loading: ProgressView().frame(maxWidth: .infinity)
            case .failed(let error): ErrorStateView(error: error) { reload() }
            case .loaded(let clips):
                if clips.isEmpty { EmptyStateView(title: "No clips with this tag.") }
                ClipRows(clips: clips)
                if vm.canLoadMore {
                    ProgressView().frame(maxWidth: .infinity)
                        .task { await vm.loadMore(client: app.client, app: app, query: "", tag: String(tag)) }
                }
            }
        }
        .navigationTitle("Tag \(tag)")
        .task { await vm.load(client: app.client, app: app, query: "", tag: String(tag)) }
    }

    private func reload() { Task { await vm.load(client: app.client, app: app, query: "", tag: String(tag)) } }
}
