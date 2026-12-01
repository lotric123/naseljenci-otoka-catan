import Foundation
import ImageIO
import UIKit

final class AnimatedAssetSequence {
    let frames: [UIImage]
    let durations: [TimeInterval]
    let totalDuration: TimeInterval

    init(frames: [UIImage], durations: [TimeInterval]) {
        self.frames = frames
        self.durations = durations
        self.totalDuration = max(0.1, durations.reduce(0, +))
    }

    func frame(at time: TimeInterval) -> UIImage? {
        guard !frames.isEmpty else { return nil }
        if frames.count == 1 { return frames[0] }
        let mod = time.truncatingRemainder(dividingBy: totalDuration)
        var elapsed: TimeInterval = 0
        for (idx, dur) in durations.enumerated() {
            elapsed += dur
            if mod <= elapsed {
                return frames[idx]
            }
        }
        return frames.last
    }
}

final class TileAnimationController: ObservableObject {
    static let shared = TileAnimationController()

    @Published private(set) var isReady: Bool = false

    private var animatedCache: [String: AnimatedAssetSequence] = [:]
    private var staticCache: [String: UIImage] = [:]
    private let queue = DispatchQueue(label: "si.otoknaseljencev.animations", qos: .utility)

    private init() {
        preloadAll()
    }

    func image(forAnimatedPath animatedPath: String, fallbackStaticPath: String? = nil, at time: TimeInterval) -> UIImage? {
        if let seq = animatedCache[animatedPath], let frame = seq.frame(at: time) {
            return frame
        }
        if let fallbackStaticPath, let img = staticCache[fallbackStaticPath] {
            return img
        }
        return staticCache[animatedPath]
    }

    func staticImage(for relativePath: String) -> UIImage? {
        staticCache[relativePath]
    }

    private func preloadAll() {
        queue.async { [weak self] in
            guard let self, let resourceURL = Bundle.main.resourceURL else { return }

            var staticLoaded: [String: UIImage] = [:]
            var animatedLoaded: [String: AnimatedAssetSequence] = [:]

            let staticPaths = [
                "gfx/gore_ruda.png",
                "gfx/gozd_les.png",
                "gfx/hribi_opeka.png",
                "gfx/morje_voda.png",
                "gfx/pasniki_ovce.png",
                "gfx/polja_zito.png",
                "gfx/puscava.png"
            ]
            for rel in staticPaths {
                let url = resourceURL.appendingPathComponent(rel)
                if let img = UIImage(contentsOfFile: url.path) {
                    staticLoaded[rel] = img
                }
            }

            let animeDir = resourceURL.appendingPathComponent("gfx/anime", isDirectory: true)
            if let files = try? FileManager.default.contentsOfDirectory(at: animeDir, includingPropertiesForKeys: nil) {
                for fileURL in files where fileURL.pathExtension.lowercased() == "webp" {
                    let rel = "gfx/anime/\(fileURL.lastPathComponent)"
                    if let seq = Self.decodeAnimatedWebP(at: fileURL) {
                        animatedLoaded[rel] = seq
                        if let first = seq.frames.first {
                            staticLoaded[rel] = first
                        }
                    }
                }
            }

            DispatchQueue.main.async {
                self.staticCache = staticLoaded
                self.animatedCache = animatedLoaded
                self.isReady = true
            }
        }
    }

    private static func decodeAnimatedWebP(at url: URL) -> AnimatedAssetSequence? {
        guard let source = CGImageSourceCreateWithURL(url as CFURL, nil) else { return nil }
        let count = CGImageSourceGetCount(source)
        guard count > 0 else { return nil }

        var frames: [UIImage] = []
        var durations: [TimeInterval] = []
        frames.reserveCapacity(count)
        durations.reserveCapacity(count)

        let step = count > 24 ? 2 : 1
        var idx = 0
        while idx < count {
            if let cgImg = CGImageSourceCreateImageAtIndex(source, idx, nil) {
                frames.append(UIImage(cgImage: cgImg))
                let frameDur = frameDuration(source: source, index: idx) * Double(step)
                durations.append(max(0.05, frameDur))
            }
            idx += step
        }
        guard !frames.isEmpty else { return nil }
        return AnimatedAssetSequence(frames: frames, durations: durations)
    }

    private static func frameDuration(source: CGImageSource, index: Int) -> TimeInterval {
        guard let props = CGImageSourceCopyPropertiesAtIndex(source, index, nil) as? [CFString: Any] else {
            return 0.08
        }
        if let webpDict = props[kCGImagePropertyWebPDictionary] as? [CFString: Any] {
            if let unclamped = webpDict[kCGImagePropertyWebPUnclampedDelayTime] as? Double, unclamped > 0 {
                return unclamped
            }
            if let delay = webpDict[kCGImagePropertyWebPDelayTime] as? Double, delay > 0 {
                return delay
            }
        }
        return 0.08
    }
}
