import AVFoundation
import Foundation

final class BackgroundMusicManager: NSObject, AVAudioPlayerDelegate {
    static let shared = BackgroundMusicManager()

    var isMuted: Bool = false {
        didSet {
            updateMuteState()
        }
    }

    private let trackNames = [
        "salt_and_silver",
        "the_first_harvest",
        "the_merchant_s_horizon",
        "tome_timber_and_anvil"
    ]

    private var playlist: [URL] = []
    private var currentIndex: Int = 0
    private var player: AVAudioPlayer?
    private let targetVolume: Float = 0.34

    private override init() {
        super.init()
        loadTracks()
    }

    private func loadTracks() {
        guard let resourceURL = Bundle.main.resourceURL else { return }
        let sfxDir = resourceURL.appendingPathComponent("SFX", isDirectory: true)
        playlist = trackNames.compactMap { name in
            let url = sfxDir.appendingPathComponent("\(name).mp3")
            return FileManager.default.fileExists(atPath: url.path) ? url : nil
        }.shuffled()
    }

    func startIfNeeded() {
        guard !playlist.isEmpty else { return }
        if let player, player.isPlaying { return }
        playCurrentTrack()
    }

    func pause() {
        player?.pause()
    }

    func resume() {
        if player != nil {
            player?.volume = isMuted ? 0.0 : targetVolume
            player?.play()
        } else {
            startIfNeeded()
        }
    }

    private func updateMuteState() {
        player?.volume = isMuted ? 0.0 : targetVolume
    }

    private func playCurrentTrack() {
        guard !playlist.isEmpty else { return }
        if currentIndex >= playlist.count {
            playlist.shuffle()
            currentIndex = 0
        }
        let url = playlist[currentIndex]
        do {
            let newPlayer = try AVAudioPlayer(contentsOf: url)
            newPlayer.delegate = self
            newPlayer.volume = isMuted ? 0.0 : targetVolume
            newPlayer.prepareToPlay()
            newPlayer.play()
            self.player = newPlayer
        } catch {
            currentIndex += 1
            if currentIndex < playlist.count {
                playCurrentTrack()
            }
        }
    }

    func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) {
        currentIndex += 1
        playCurrentTrack()
    }
}
