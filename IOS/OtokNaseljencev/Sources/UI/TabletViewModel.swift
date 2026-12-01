import Combine
import Foundation
import SwiftUI
import UIKit

@MainActor
final class TabletViewModel: ObservableObject {
    @Published private(set) var state: GameState
    @Published var isHostControllingLocalPlayer: Bool = true
    @Published var localControlPlayerId: String? = nil
    @Published var activeErrorBanner: String? = nil
    @Published var serverURL: String = ""
    @Published var qrImage: UIImage? = nil
    @Published var showQRPopover: Bool = false
    @Published var showRulesSheet: Bool = false
    @Published var showLocalControlSheet: Bool = false
    @Published var sfxMuted: Bool = false {
        didSet {
            TableSoundManager.shared.isMuted = sfxMuted
            UserDefaults.standard.set(sfxMuted, forKey: "sfx_muted")
        }
    }
    @Published var musicMuted: Bool = false {
        didSet {
            BackgroundMusicManager.shared.isMuted = musicMuted
            UserDefaults.standard.set(musicMuted, forKey: "music_muted")
        }
    }
    @Published var rotationMode: BoardRotationMode = .followActivePlayer {
        didSet {
            UserDefaults.standard.set(rotationMode.rawValue, forKey: "board_rotation_mode")
        }
    }
    @Published var pendingRobberTileId: Int? = nil
    @Published var showDiceOverlay: Bool = false
    @Published private(set) var canUndo: Bool = false
    @Published private(set) var hasSavedGame: Bool = false

    private let engine = GameEngine.shared
    private let botEngine = BotEngine.shared
    private let server = GameWebSocketServer(port: 8080)
    private let storage = GameStateStorage.shared

    private var undoStack: [GameState] = []
    private var botTask: Task<Void, Never>? = nil
    private var diceOverlayTask: Task<Void, Never>? = nil
    private var errorDismissTask: Task<Void, Never>? = nil

    init() {
        let initialLobby = GameEngine.shared.createLobbyState()
        self.state = initialLobby

        self.sfxMuted = UserDefaults.standard.bool(forKey: "sfx_muted")
        self.musicMuted = UserDefaults.standard.bool(forKey: "music_muted")
        if let rawRot = UserDefaults.standard.string(forKey: "board_rotation_mode"),
           let mode = BoardRotationMode(rawValue: rawRot) {
            self.rotationMode = mode
        }

        TableSoundManager.shared.isMuted = self.sfxMuted
        BackgroundMusicManager.shared.isMuted = self.musicMuted

        if let saved = storage.load(), saved.phase != .LOBBY {
            self.hasSavedGame = true
        }

        setupNetwork()
    }

    // MARK: - Lifecycle

    func onAppear() {
        BackgroundMusicManager.shared.startIfNeeded()
        refreshServerAddress()
        server.start()
        maybeScheduleBotTurn()
    }

    func onBackground() {
        BackgroundMusicManager.shared.pause()
    }

    func onForeground() {
        BackgroundMusicManager.shared.resume()
        refreshServerAddress()
    }

    private func setupNetwork() {
        server.initialPublicStateProvider = { [weak self] in
            guard let self else {
                return StateProjector.toPublic(GameEngine.shared.createLobbyState())
            }
            return StateProjector.toPublic(self.state)
        }

        server.onCommand = { [weak self] connId, command in
            guard let self else { return }
            self.handleRemoteCommand(connId: connId, command: command)
        }

        server.onClientDisconnected = { [weak self] _, playerId in
            guard let self, let pId = playerId,
                  let idx = self.state.players.firstIndex(where: { $0.id == pId }) else { return }
            self.state.players[idx].isConnected = false
            self.server.broadcastState(self.state)
        }
    }

    func refreshServerAddress() {
        let ip = NetworkUtils.localIPv4Address() ?? "localhost"
        let url = "http://\(ip):\(server.port)"
        serverURL = url
        qrImage = NetworkUtils.generateQRCode(from: url)
    }

    // MARK: - Lobby Actions

    func addLocalPlayer(name: String, seat: SeatPosition, color: PlayerColor) {
        let res = engine.addPlayer(state, name: name, seat: seat, color: color, isBot: false)
        handleEngineResult(res, pushUndo: false)
        TableSoundManager.shared.play(.uiKlik)
    }

    func addBotPlayer(name: String, seat: SeatPosition, color: PlayerColor, difficulty: BotDifficulty) {
        let finalName = name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            ? "Bot \(seat.labelSl)"
            : name
        let res = engine.addPlayer(state, name: finalName, seat: seat, color: color, isBot: true, botDifficulty: difficulty)
        handleEngineResult(res, pushUndo: false)
        TableSoundManager.shared.play(.uiKlik)
    }

    func updatePlayer(playerId: String, seat: SeatPosition?, color: PlayerColor?) {
        let res = engine.updatePlayerSeatOrColor(state, playerId: playerId, seat: seat, color: color)
        handleEngineResult(res, pushUndo: false)
        TableSoundManager.shared.play(.uiKlik)
    }

    func removePlayer(playerId: String) {
        let res = engine.removePlayer(state, playerId: playerId)
        handleEngineResult(res, pushUndo: false)
        TableSoundManager.shared.play(.uiKlik)
    }

    func startGame() {
        let res = engine.startGame(state)
        if case let .success(next) = res {
            undoStack.removeAll()
            canUndo = false
            commitState(next, prev: state, trackUndo: false)
            TableSoundManager.shared.play(.potezaZacetek)
        } else {
            handleEngineResult(res, pushUndo: false)
        }
    }

    func resumeSavedGame() {
        guard let saved = storage.load() else { return }
        undoStack.removeAll()
        canUndo = false
        state = saved
        hasSavedGame = false
        server.broadcastState(state)
        maybeScheduleBotTurn()
        TableSoundManager.shared.play(.uiKlik)
    }

    func returnToLobby() {
        botTask?.cancel()
        undoStack.removeAll()
        canUndo = false
        let fresh = engine.createLobbyState()
        state = fresh
        storage.clear()
        hasSavedGame = false
        pendingRobberTileId = nil
        localControlPlayerId = nil
        server.broadcastState(fresh)
        TableSoundManager.shared.play(.uiKlik)
    }

    func toggleRotationMode() {
        rotationMode = (rotationMode == .followActivePlayer) ? .fixed : .followActivePlayer
        TableSoundManager.shared.play(.uiKlik)
    }

    func undoLastMove() {
        guard let prev = undoStack.popLast() else { return }
        canUndo = !undoStack.isEmpty
        botTask?.cancel()
        state = prev
        pendingRobberTileId = nil
        storage.save(prev)
        server.broadcastState(prev)
        maybeScheduleBotTurn()
        TableSoundManager.shared.play(.uiKlik)
    }

    // MARK: - Board Tap Interaction

    var interactiveLocalPlayerId: String? {
        if let active = state.activePlayer, !active.isBot {
            return active.id
        }
        return localControlPlayerId
    }

    func onVertexTapped(_ vertexId: Int) {
        guard let playerId = interactiveLocalPlayerId else { return }
        switch state.phase {
        case .ZACETNA_POSTAVITEV_NASELJA:
            submitLocalCommand(.buildSettlement(playerId: playerId, vertexId: vertexId))
        case .GLAVNA_FAZA:
            let intent = state.buildIntentByPlayer[playerId] ?? .NONE
            if intent == .CITY {
                submitLocalCommand(.upgradeToCity(playerId: playerId, vertexId: vertexId))
            } else if intent == .SETTLEMENT {
                submitLocalCommand(.buildSettlement(playerId: playerId, vertexId: vertexId))
            } else if state.buildings.contains(where: { $0.vertexId == vertexId && $0.ownerId == playerId && $0.type == .NASELJE }) {
                submitLocalCommand(.upgradeToCity(playerId: playerId, vertexId: vertexId))
            } else {
                submitLocalCommand(.buildSettlement(playerId: playerId, vertexId: vertexId))
            }
        default:
            break
        }
    }

    func onEdgeTapped(_ edgeId: Int) {
        guard let playerId = interactiveLocalPlayerId else { return }
        switch state.phase {
        case .ZACETNA_POSTAVITEV_CESTE, .GRADNJA_CEST_KARTA:
            submitLocalCommand(.buildRoad(playerId: playerId, edgeId: edgeId))
        case .GLAVNA_FAZA:
            let intent = state.buildIntentByPlayer[playerId] ?? .NONE
            if intent == .ROAD || intent == .NONE {
                submitLocalCommand(.buildRoad(playerId: playerId, edgeId: edgeId))
            }
        default:
            break
        }
    }

    func onTileTapped(_ tileId: Int) {
        guard state.phase == .PREMIK_ROPARJA,
              let playerId = interactiveLocalPlayerId,
              tileId != state.robber.tileId else { return }

        let victims = engine.eligibleRobberVictims(state, tileId: tileId, thiefId: playerId)
        if victims.count > 1 {
            pendingRobberTileId = tileId
            TableSoundManager.shared.play(.uiKlik)
        } else {
            submitLocalCommand(.moveRobber(playerId: playerId, tileId: tileId, victimPlayerId: victims.first?.id))
        }
    }

    func confirmRobberVictim(_ victimId: String?) {
        guard let tileId = pendingRobberTileId,
              let playerId = interactiveLocalPlayerId else {
            pendingRobberTileId = nil
            return
        }
        pendingRobberTileId = nil
        submitLocalCommand(.moveRobber(playerId: playerId, tileId: tileId, victimPlayerId: victimId))
    }

    func openLocalControls(for playerId: String? = nil) {
        if let playerId {
            localControlPlayerId = playerId
        } else if let pendingDiscard = state.players.first(where: { !$0.isBot && state.pendingDiscardPlayerIds.contains($0.id) }) {
            localControlPlayerId = pendingDiscard.id
        } else if let active = state.activePlayer, !active.isBot {
            localControlPlayerId = active.id
        } else if let firstHuman = state.players.first(where: { !$0.isBot }) {
            localControlPlayerId = firstHuman.id
        }
        if localControlPlayerId != nil {
            showLocalControlSheet = true
            TableSoundManager.shared.play(.uiKlik)
        }
    }

    // MARK: - Command Dispatch

    func submitLocalCommand(_ command: ClientCommand) {
        let prev = state
        let res = engine.applyCommand(prev, command: command)
        switch res {
        case let .success(next):
            let allowUndo: Bool
            if case .rollDice = command {
                undoStack.removeAll()
                allowUndo = false
            } else {
                allowUndo = true
            }
            commitState(next, prev: prev, trackUndo: allowUndo, command: command)
        case let .failure(msg):
            showError(msg)
            TableSoundManager.shared.play(.uiNapaka)
        }
    }

    private func handleRemoteCommand(connId: String, command: ClientCommand) {
        let prev = state
        let res = engine.applyCommand(prev, command: command)
        switch res {
        case let .success(next):
            if case let .joinGame(playerName, _, _) = command {
                if let matched = next.players.first(where: { !$0.isBot && $0.name.lowercased() == playerName.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() }) {
                    server.bindPlayerToSession(connectionId: connId, playerId: matched.id)
                    server.sendToSession(
                        connectionId: connId,
                        message: .joinAccepted(
                            playerId: matched.id,
                            playerName: matched.name,
                            color: matched.color,
                            seat: matched.seat
                        )
                    )
                }
            }
            let allowUndo: Bool
            if case .rollDice = command {
                undoStack.removeAll()
                allowUndo = false
            } else {
                allowUndo = true
            }
            commitState(next, prev: prev, trackUndo: allowUndo, command: command)
        case let .failure(msg):
            server.sendToSession(connectionId: connId, message: .actionError(message: msg))
            TableSoundManager.shared.play(.uiNapaka)
        }
    }

    private func handleEngineResult(_ result: ActionResult, pushUndo: Bool) {
        switch result {
        case let .success(next):
            commitState(next, prev: state, trackUndo: pushUndo)
        case let .failure(msg):
            showError(msg)
            TableSoundManager.shared.play(.uiNapaka)
        }
    }

    private func commitState(_ next: GameState, prev: GameState, trackUndo: Bool, command: ClientCommand? = nil) {
        if trackUndo && prev.phase != .LOBBY {
            undoStack.append(prev)
            if undoStack.count > 50 {
                undoStack.removeFirst()
            }
            canUndo = !undoStack.isEmpty
        } else if !trackUndo {
            canUndo = !undoStack.isEmpty
        }

        state = next
        if next.phase != .LOBBY {
            storage.save(next)
        }
        server.broadcastState(next)
        playTransitionSounds(prev: prev, next: next, command: command)
        maybeTriggerDiceOverlay(prev: prev, next: next, command: command)
        maybeScheduleBotTurn()
    }

    private func maybeTriggerDiceOverlay(prev: GameState, next: GameState, command: ClientCommand?) {
        if case .rollDice = command, next.lastDiceRoll != nil {
            diceOverlayTask?.cancel()
            showDiceOverlay = true
            diceOverlayTask = Task { [weak self] in
                try? await Task.sleep(nanoseconds: 1_900_000_000)
                guard !Task.isCancelled else { return }
                self?.showDiceOverlay = false
            }
        }
    }

    private func playTransitionSounds(prev: GameState, next: GameState, command: ClientCommand?) {
        let sfx = TableSoundManager.shared

        if next.winnerPlayerId != nil && prev.winnerPlayerId == nil {
            sfx.play(.zmagaFanfare)
            return
        }

        if let cmd = command {
            switch cmd {
            case .rollDice:
                sfx.play(.kockeMet)
                if next.lastDiceRoll?.sum == 7 {
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                        sfx.play(.kockeSedmica)
                    }
                } else {
                    // Check resource gains
                    var gainedTypes: Set<ResourceType> = []
                    for pNext in next.players {
                        if let pPrev = prev.player(byId: pNext.id) {
                            for res in ResourceType.allCases where (pNext.surovine[res] ?? 0) > (pPrev.surovine[res] ?? 0) {
                                gainedTypes.insert(res)
                            }
                        }
                    }
                    if !gainedTypes.isEmpty {
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.45) {
                            sfx.play(.surovinaPrejemKart)
                            for (i, res) in Array(gainedTypes).prefix(3).enumerated() {
                                DispatchQueue.main.asyncAfter(deadline: .now() + Double(i) * 0.14) {
                                    sfx.play(SoundEffect.forResource(res), volume: 0.65)
                                }
                            }
                        }
                    }
                }
            case .discardCards:
                sfx.play(.roparOdmetKart)
            case .moveRobber:
                sfx.play(.roparPremik)
                let prevTotal = prev.players.reduce(0) { $0 + $1.totalResourceCount }
                let nextTotal = next.players.reduce(0) { $0 + $1.totalResourceCount }
                if prevTotal == nextTotal && prev.log.last != next.log.last && (next.log.last?.contains("ukradel") == true) {
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.2) {
                        sfx.play(.roparKraja)
                    }
                }
            case .buildRoad:
                sfx.play(.gradnjaCesta)
            case .buildSettlement:
                sfx.play(.gradnjaVas)
            case .upgradeToCity:
                sfx.play(.gradnjaMesto)
            case .buyDevCard:
                sfx.play(.kartaRazvojaNakup)
            case .playDevCard:
                if next.phase == .PREMIK_ROPARJA {
                    sfx.play(.kartaRazvojaVitez)
                } else {
                    sfx.play(.kartaRazvojaPosebna)
                }
            case .proposeTrade:
                sfx.play(.trgovanjePonudba)
            case let .respondTrade(_, _, accept):
                sfx.play(accept ? .trgovanjeSprejeto : .trgovanjeZavrnjeno)
            case .bankTrade:
                sfx.play(.trgovanjeSprejeto)
            case .endTurn:
                sfx.play(.potezaKonec)
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.25) {
                    sfx.play(.potezaZacetek)
                }
            case .joinGame, .cancelTrade, .selectBuildIntent:
                break
            }
        }

        // Special card achievements (Longest Road / Largest Army)
        let prevAwarded = prev.players.contains { $0.hasLongestRoad } || prev.players.contains { $0.hasLargestArmy }
        let newLongest = next.players.first { $0.hasLongestRoad }?.id != prev.players.first { $0.hasLongestRoad }?.id
        let newArmy = next.players.first { $0.hasLargestArmy }?.id != prev.players.first { $0.hasLargestArmy }?.id
        if (newLongest && next.players.contains { $0.hasLongestRoad }) ||
            (newArmy && next.players.contains { $0.hasLargestArmy }) {
            _ = prevAwarded
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.22) {
                sfx.play(.dosezekPosebnaKarta)
            }
        }
    }

    private func maybeScheduleBotTurn() {
        botTask?.cancel()
        guard state.phase != .LOBBY && state.phase != .KONEC_IGRE else { return }

        guard let cmd = botEngine.decideNextCommand(state: state) else { return }
        botTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 720_000_000)
            guard !Task.isCancelled, let self else { return }
            self.submitLocalCommand(cmd)
        }
    }

    func showError(_ message: String) {
        activeErrorBanner = message
        errorDismissTask?.cancel()
        errorDismissTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 3_200_000_000)
            guard !Task.isCancelled else { return }
            self?.activeErrorBanner = nil
        }
    }
}
