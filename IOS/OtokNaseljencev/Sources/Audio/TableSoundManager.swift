import AVFoundation
import Foundation

final class TableSoundManager: NSObject, AVAudioPlayerDelegate {
    static let shared = TableSoundManager()

    var isMuted: Bool = false

    private var cachedAudioData: [SoundEffect: Data] = [:]
    private var activePlayers: Set<AVAudioPlayer> = []
    private let queue = DispatchQueue(label: "si.otoknaseljencev.sfx", qos: .userInitiated)
    private var lastPlayedTime: [SoundEffect: TimeInterval] = [:]

    private override init() {
        super.init()
        configureAudioSession()
        preloadAll()
    }

    private func configureAudioSession() {
        #if os(iOS)
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .default, options: [.mixWithOthers])
        try? session.setActive(true)
        #endif
    }

    private func preloadAll() {
        queue.async { [weak self] in
            guard let self, let resourceURL = Bundle.main.resourceURL else { return }
            let sfxDir = resourceURL.appendingPathComponent("SFX/sfx", isDirectory: true)
            var loaded: [SoundEffect: Data] = [:]
            for effect in SoundEffect.allCases {
                let fileURL = sfxDir.appendingPathComponent("\(effect.rawValue).wav")
                if let data = try? Data(contentsOf: fileURL) {
                    loaded[effect] = data
                }
            }
            self.cachedAudioData = loaded
        }
    }

    func play(_ effect: SoundEffect, volume: Float = 0.9) {
        guard !isMuted else { return }
        queue.async { [weak self] in
            guard let self else { return }
            let now = Date.timeIntervalSinceReferenceDate
            if let prev = self.lastPlayedTime[effect], now - prev < 0.06 {
                return
            }
            self.lastPlayedTime[effect] = now

            guard let data = self.cachedAudioData[effect] else { return }
            do {
                let player = try AVAudioPlayer(data: data)
                player.delegate = self
                player.volume = min(1.0, max(0.0, volume))
                if self.activePlayers.count >= 16, let oldest = self.activePlayers.first {
                    oldest.stop()
                    self.activePlayers.remove(oldest)
                }
                self.activePlayers.insert(player)
                player.prepareToPlay()
                player.play()
            } catch {
                // Ignore transient audio playback failure
            }
        }
    }

    func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) {
        queue.async { [weak self] in
            self?.activePlayers.remove(player)
        }
    }
}
