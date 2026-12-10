import SwiftUI
import AVKit
import Combine

@MainActor
final class PlayerModel: ObservableObject {
    let player: AVPlayer
    @Published var failure: String?
    private var cancellable: AnyCancellable?

    init(url: URL) {
        let item = AVPlayerItem(url: url)
        player = AVPlayer(playerItem: item)
        cancellable = item.publisher(for: \.status).receive(on: DispatchQueue.main).sink { [weak self] status in
            if status == .failed { self?.failure = item.error?.localizedDescription ?? "Playback failed." }
        }
        player.play()
    }

    deinit { player.pause() }
}

/// AVKit player with system controls, rotation and Picture in Picture (needs the audio background mode).
struct AVPlayerControllerView: UIViewControllerRepresentable {
    let player: AVPlayer

    func makeUIViewController(context: Context) -> AVPlayerViewController {
        let vc = AVPlayerViewController()
        vc.player = player
        vc.allowsPictureInPicturePlayback = true
        vc.canStartPictureInPictureAutomaticallyFromInline = true
        return vc
    }

    func updateUIViewController(_ vc: AVPlayerViewController, context: Context) {}
}

struct PlayerScreen: View {
    @StateObject private var model: PlayerModel
    private let onRetry: () -> Void

    init(url: URL, onRetry: @escaping () -> Void) {
        _model = StateObject(wrappedValue: PlayerModel(url: url))
        self.onRetry = onRetry
    }

    var body: some View {
        ZStack {
            AVPlayerControllerView(player: model.player)
            if let failure = model.failure {
                VStack(spacing: 8) {
                    Text(failure).multilineTextAlignment(.center)
                    Button("Try again", action: onRetry).buttonStyle(.borderedProminent)
                }
                .padding()
                .background(.black.opacity(0.8))
            }
        }
        .aspectRatio(16 / 9, contentMode: .fit)
        .clipShape(RoundedRectangle(cornerRadius: 8))
    }
}
