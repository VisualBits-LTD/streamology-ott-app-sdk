import AVKit
import SwiftUI

@MainActor
final class PlayerModel: ObservableObject {
    let player: AVPlayer
    @Published var failure: String?
    private var observation: NSKeyValueObservation?

    init(url: URL) {
        let item = AVPlayerItem(url: url)
        player = AVPlayer(playerItem: item)
        observation = item.observe(\.status, options: [.new]) { [weak self] item, _ in
            guard item.status == .failed else { return }
            let message = item.error?.localizedDescription ?? "Playback failed."
            Task { @MainActor in self?.failure = message }
        }
    }

    func start() { player.play() }
    func stop() { player.pause() }
}

/// AVKit full-screen playback with the system transport controls (Siri Remote).
struct PlayerScreen: View {
    @StateObject private var model: PlayerModel
    @Environment(\.dismiss) private var dismiss

    init(url: URL) { _model = StateObject(wrappedValue: PlayerModel(url: url)) }

    var body: some View {
        Group {
            if let failure = model.failure {
                ErrorStateView(
                    error: UserFacingError(title: "Playback failed", message: failure, symbol: "play.slash"),
                    retry: { dismiss() }
                )
            } else {
                VideoPlayer(player: model.player).ignoresSafeArea()
            }
        }
        .onAppear { model.start() }
        .onDisappear { model.stop() }
    }
}
