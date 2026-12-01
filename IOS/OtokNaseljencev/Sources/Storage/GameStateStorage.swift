import Foundation

final class GameStateStorage {
    static let shared = GameStateStorage()

    private let fileManager = FileManager.default
    private let fileName = "saved_game.json"

    private var fileURL: URL? {
        guard let dir = fileManager.urls(for: .applicationSupportDirectory, in: .userDomainMask).first else {
            return nil
        }
        let appDir = dir.appendingPathComponent("OtokNaseljencev", isDirectory: true)
        if !fileManager.fileExists(atPath: appDir.path) {
            try? fileManager.createDirectory(at: appDir, withIntermediateDirectories: true)
        }
        return appDir.appendingPathComponent(fileName)
    }

    private init() {}

    func save(_ state: GameState) {
        guard let url = fileURL,
              let data = try? WireJson.encoder.encode(state) else { return }
        try? data.write(to: url, options: .atomic)
    }

    func load() -> GameState? {
        guard let url = fileURL,
              fileManager.fileExists(atPath: url.path),
              let data = try? Data(contentsOf: url) else { return nil }
        return try? WireJson.decoder.decode(GameState.self, from: data)
    }

    func clear() {
        guard let url = fileURL, fileManager.fileExists(atPath: url.path) else { return }
        try? fileManager.removeItem(at: url)
    }
}
