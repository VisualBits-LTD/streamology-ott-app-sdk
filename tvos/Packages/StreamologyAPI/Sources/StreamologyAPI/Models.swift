import Foundation

// Hand-written domain models. They are decoded (snake_case) from the generated types, so the
// app never depends on generator naming details and a contract change surfaces in one place.

public struct Pagination: Codable, Hashable, Sendable {
    public let currentPage: Int
    public let perPage: Int
    public let total: Int
    public let lastPage: Int
}

public struct Page<Item: Sendable>: Sendable {
    public let items: [Item]
    public let pagination: Pagination
}

public struct PlaybackUrls: Codable, Hashable, Sendable {
    public let hls: URL?
    public let hlsLowLatency: URL?
    public let dvr: URL?
    public let thumbnail: URL?
    /// Template with a literal `{timestamp}` placeholder, so it is kept as a string.
    public let dvrThumbnail: String?
}

public struct StreamStatus: Codable, Hashable, Sendable, Identifiable {
    public let id: Int
    public let name: String
    public let status: String
    public let state: String
    public let lastUpdated: Date?
    public let stale: Bool
}

public struct PlayerRef: Codable, Hashable, Sendable {
    public let id: Int
    public let name: String
}

public struct PlayerConfig: Codable, Hashable, Sendable {
    public let player: PlayerRef
    public let projectId: String
    public let version: Int
    public let schemaVersion: Int
}

public struct LiveStream: Codable, Hashable, Sendable, Identifiable {
    public let id: Int
    public let name: String
    public let title: String
    public let enabled: Bool
    public let onDemand: Bool
    public let tags: [Int]
    public let urls: PlaybackUrls

    /// Preferred live URL: low-latency HLS when offered, otherwise standard HLS.
    public var playbackURL: URL? { urls.hlsLowLatency ?? urls.hls }
    /// A stream with no playback URL or disabled is an offline stream, distinct from a network failure.
    public var isOffline: Bool { !enabled || playbackURL == nil }
}

public struct ClipStreamRef: Codable, Hashable, Sendable {
    public let id: Int
    public let name: String
    public let title: String
}

public struct ClipMedia: Codable, Hashable, Sendable {
    public let video: URL?
    public let download: URL?
    public let thumbnail: URL?
    public let expiresAt: Date
}

public struct Clip: Codable, Hashable, Sendable, Identifiable {
    public let id: Int
    public let name: String
    public let description: String?
    public let stream: ClipStreamRef?
    public let start: Date
    public let end: Date
    public let duration: Int
    public let tags: [Int]
    public let status: String
    public let media: ClipMedia?

    /// Imported clips (no stream) are the app's "media files".
    public var isMediaFile: Bool { stream == nil }
}

public struct LoginResult: Sendable, Equatable {
    public let token: String
    public let expiresIn: Int
}
