import Foundation

enum ActionResult {
    case success(GameState)
    case failure(String)
}

final class GameEngine {
    static let shared = GameEngine()
    private let topology = BoardTopology.shared

    private init() {}

    func createLobbyState() -> GameState {
        let tiles = BoardGenerator.generateTiles(topology: topology)
        let ports = BoardGenerator.generatePorts(topology: topology)
        let desertId = tiles.first { $0.type == .PUSCAVA }?.id ?? 0
        return GameState(
            gameId: UUID().uuidString.prefix(8).lowercased(),
            phase: .LOBBY,
            turnNumber: 0,
            players: [],
            activePlayerIndex: 0,
            tiles: tiles,
            ports: ports,
            roads: [],
            buildings: [],
            robber: Robber(tileId: desertId),
            devCardDeck: BoardGenerator.generateDevCardDeck(),
            log: ["Igra je v čakalnici (Lobby)."]
        )
    }

    func addPlayer(
        _ state: GameState,
        name: String,
        seat: SeatPosition,
        color: PlayerColor,
        isBot: Bool = false,
        botDifficulty: BotDifficulty = .SREDNJA
    ) -> ActionResult {
        guard state.phase == .LOBBY else {
            return .failure("Igralce lahko dodajaš samo v avli.")
        }
        guard state.players.count < 4 else {
            return .failure("Največje število igralcev je 4.")
        }
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            return .failure("Ime igralca ne sme biti prazno.")
        }
        if state.players.contains(where: { $0.seat == seat }) {
            return .failure("Sedež \(seat.labelSl) je že zaseden.")
        }
        if state.players.contains(where: { $0.color == color }) {
            return .failure("Barva \(color.labelSl) je že zasedena.")
        }

        var next = state
        let newPlayer = PlayerState(
            id: UUID().uuidString.prefix(8).lowercased(),
            name: trimmed,
            color: color,
            seat: seat,
            isBot: isBot,
            botDifficulty: botDifficulty,
            isConnected: true
        )
        next.players.append(newPlayer)
        next = appendLog(next, "\(trimmed)\(isBot ? " (Bot)" : "") se je pridružil igri.")
        return .success(next)
    }

    func updatePlayerSeatOrColor(
        _ state: GameState,
        playerId: String,
        seat: SeatPosition?,
        color: PlayerColor?
    ) -> ActionResult {
        guard state.phase == .LOBBY else {
            return .failure("Nastavitve igralcev lahko spreminjaš samo v avli.")
        }
        guard let idx = state.players.firstIndex(where: { $0.id == playerId }) else {
            return .failure("Igralec ne obstaja.")
        }
        if let newSeat = seat,
           state.players.contains(where: { $0.id != playerId && $0.seat == newSeat }) {
            return .failure("Sedež \(newSeat.labelSl) je že zaseden.")
        }
        if let newColor = color,
           state.players.contains(where: { $0.id != playerId && $0.color == newColor }) {
            return .failure("Barva \(newColor.labelSl) je že zasedena.")
        }
        var next = state
        if let newSeat = seat { next.players[idx].seat = newSeat }
        if let newColor = color { next.players[idx].color = newColor }
        return .success(next)
    }

    func removePlayer(_ state: GameState, playerId: String) -> ActionResult {
        guard state.phase == .LOBBY else {
            return .failure("Igralce lahko odstraniš samo v avli.")
        }
        guard let target = state.player(byId: playerId) else {
            return .failure("Igralec ne obstaja.")
        }
        var next = state
        next.players.removeAll { $0.id == playerId }
        next = appendLog(next, "\(target.name) je zapustil avlo.")
        return .success(next)
    }

    func startGame(_ state: GameState) -> ActionResult {
        guard state.phase == .LOBBY else {
            return .failure("Igra se je že začela.")
        }
        guard state.players.count >= 2 && state.players.count <= 4 else {
            return .failure("Za začetek igre sta potrebna vsaj 2 in največ 4 igralci.")
        }

        let tiles = BoardGenerator.generateTiles(topology: topology)
        let ports = BoardGenerator.generatePorts(topology: topology)
        let desertId = tiles.first { $0.type == .PUSCAVA }?.id ?? 0
        let n = state.players.count
        let forward = Array(0..<n)
        let setupOrder = forward + forward.reversed()

        let resetPlayers = state.players.map { p -> PlayerState in
            var copy = p
            copy.surovine = Dictionary(uniqueKeysWithValues: ResourceType.allCases.map { ($0, 0) })
            copy.devCards = []
            copy.playedKnights = 0
            copy.roadLength = 0
            copy.hasLongestRoad = false
            copy.hasLargestArmy = false
            copy.publicVictoryPoints = 0
            copy.hiddenVictoryPoints = 0
            return copy
        }

        var next = GameState(
            gameId: state.gameId,
            phase: .ZACETNA_POSTAVITEV_NASELJA,
            turnNumber: 0,
            players: resetPlayers,
            activePlayerIndex: setupOrder[0],
            tiles: tiles,
            ports: ports,
            roads: [],
            buildings: [],
            robber: Robber(tileId: desertId),
            devCardDeck: BoardGenerator.generateDevCardDeck(),
            lastDiceRoll: nil,
            playedDevCardThisTurn: false,
            pendingDiscardPlayerIds: [],
            pendingRoadBuildingRemaining: 0,
            setupOrderIndices: setupOrder,
            setupStepIndex: 0,
            lastSetupSettlementVertexId: nil,
            activeTrades: [],
            buildIntentByPlayer: [:],
            winnerPlayerId: nil,
            log: []
        )
        let first = next.players[next.activePlayerIndex]
        next = appendLog(next, "Igra se je začela! Na vrsti za prvo naselje je \(first.name).")
        return .success(next)
    }

    func applyCommand(_ state: GameState, command: ClientCommand) -> ActionResult {
        if state.phase == .KONEC_IGRE {
            return .failure("Igra je že zaključena.")
        }

        switch command {
        case let .joinGame(playerName, preferredSeat, preferredColor):
            return handleJoinGame(state, name: playerName, preferredSeat: preferredSeat, preferredColor: preferredColor)
        case let .rollDice(playerId):
            return handleRollDice(state, playerId: playerId)
        case let .discardCards(playerId, cards):
            return handleDiscardCards(state, playerId: playerId, cards: cards)
        case let .moveRobber(playerId, tileId, victimPlayerId):
            return handleMoveRobber(state, playerId: playerId, tileId: tileId, victimPlayerId: victimPlayerId)
        case let .buildRoad(playerId, edgeId):
            return handleBuildRoad(state, playerId: playerId, edgeId: edgeId)
        case let .buildSettlement(playerId, vertexId):
            return handleBuildSettlement(state, playerId: playerId, vertexId: vertexId)
        case let .upgradeToCity(playerId, vertexId):
            return handleUpgradeToCity(state, playerId: playerId, vertexId: vertexId)
        case let .buyDevCard(playerId):
            return handleBuyDevCard(state, playerId: playerId)
        case let .playDevCard(playerId, cardId, monopolyResource, yearOfPlentyResources):
            return handlePlayDevCard(
                state,
                playerId: playerId,
                cardId: cardId,
                monopolyResource: monopolyResource,
                yearOfPlentyResources: yearOfPlentyResources
            )
        case let .proposeTrade(playerId, toPlayerId, offer, request):
            return handleProposeTrade(state, playerId: playerId, toPlayerId: toPlayerId, offer: offer, request: request)
        case let .respondTrade(playerId, tradeId, accept):
            return handleRespondTrade(state, playerId: playerId, tradeId: tradeId, accept: accept)
        case let .cancelTrade(playerId, tradeId):
            return handleCancelTrade(state, playerId: playerId, tradeId: tradeId)
        case let .bankTrade(playerId, giveResource, giveAmount, receiveResource):
            return handleBankTrade(
                state,
                playerId: playerId,
                giveResource: giveResource,
                giveAmount: giveAmount,
                receiveResource: receiveResource
            )
        case let .selectBuildIntent(playerId, intent):
            return handleSelectBuildIntent(state, playerId: playerId, intent: intent)
        case let .endTurn(playerId):
            return handleEndTurn(state, playerId: playerId)
        }
    }

    // MARK: - Command Handlers

    private func handleJoinGame(
        _ state: GameState,
        name: String,
        preferredSeat: SeatPosition?,
        preferredColor: PlayerColor?
    ) -> ActionResult {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            return .failure("Vnesi ime igralca.")
        }

        // Reconnect existing human player by name (case-insensitive)
        if let idx = state.players.firstIndex(where: { !$0.isBot && $0.name.lowercased() == trimmed.lowercased() }) {
            var next = state
            next.players[idx].isConnected = true
            next = appendLog(next, "\(next.players[idx].name) se je znova povezal.")
            return .success(next)
        }

        guard state.phase == .LOBBY else {
            return .failure("Igra je že v teku; novega igralca ni mogoče dodati.")
        }
        guard state.players.count < 4 else {
            return .failure("Miza je polna (največ 4 igralci).")
        }

        let usedSeats = Set(state.players.map { $0.seat })
        let usedColors = Set(state.players.map { $0.color })

        let chosenSeat: SeatPosition?
        if let pref = preferredSeat, !usedSeats.contains(pref) {
            chosenSeat = pref
        } else {
            chosenSeat = SeatPosition.allCases.first { !usedSeats.contains($0) }
        }

        let chosenColor: PlayerColor?
        if let pref = preferredColor, !usedColors.contains(pref) {
            chosenColor = pref
        } else {
            chosenColor = PlayerColor.allCases.first { !usedColors.contains($0) }
        }

        guard let seat = chosenSeat, let color = chosenColor else {
            return .failure("Ni več prostega sedeža ali barve.")
        }

        return addPlayer(state, name: trimmed, seat: seat, color: color, isBot: false, botDifficulty: .SREDNJA)
    }

    private func handleRollDice(_ state: GameState, playerId: String) -> ActionResult {
        guard state.phase == .MET_KOCK else {
            return .failure("Kocke je mogoče vreči samo na začetku poteze.")
        }
        guard let active = state.activePlayer, active.id == playerId else {
            return .failure("Trenutno nisi na vrsti.")
        }

        let d1 = Int.random(in: 1...6)
        let d2 = Int.random(in: 1...6)
        let roll = DiceRoll(die1: d1, die2: d2)
        var next = state
        next.lastDiceRoll = roll
        next.buildIntentByPlayer[playerId] = .NONE

        if roll.sum == 7 {
            let needDiscard = Set(next.players.filter { $0.totalResourceCount > 7 }.map { $0.id })
            if !needDiscard.isEmpty {
                next.pendingDiscardPlayerIds = needDiscard
                next.phase = .CAKANJE_NA_ODLAGANJE
                next = appendLog(next, "\(active.name) je vrgel 7! Igralci z več kot 7 kartami morajo odvreči polovico.")
            } else {
                next.phase = .PREMIK_ROPARJA
                next.buildIntentByPlayer[playerId] = .ROBBER_MOVE
                next = appendLog(next, "\(active.name) je vrgel 7! Premakni roparja.")
            }
            return .success(next)
        }

        // Distribute resources
        let activeTiles = next.tiles.filter { $0.numberToken == roll.sum && $0.id != next.robber.tileId }
        var gainsByPlayer: [String: [ResourceType: Int]] = [:]

        for tile in activeTiles {
            guard let res = tile.type.resource else { continue }
            let tileVertices = Set(topology.tiles[tile.id].vertexIds)
            for building in next.buildings where tileVertices.contains(building.vertexId) {
                let amount = building.type == .MESTO ? 2 : 1
                gainsByPlayer[building.ownerId, default: [:]][res, default: 0] += amount
            }
        }

        for idx in next.players.indices {
            let pId = next.players[idx].id
            if let gains = gainsByPlayer[pId] {
                next.players[idx].surovine = BuildCosts.addResources(next.players[idx].surovine, delta: gains)
            }
        }

        next.phase = .GLAVNA_FAZA
        next = appendLog(next, "\(active.name) je vrgel \(roll.sum) (\(d1) + \(d2)).")
        return .success(next)
    }

    private func handleDiscardCards(_ state: GameState, playerId: String, cards: [ResourceType: Int]) -> ActionResult {
        guard state.phase == .CAKANJE_NA_ODLAGANJE else {
            return .failure("Trenutno ni faza odlaganja kart.")
        }
        guard state.pendingDiscardPlayerIds.contains(playerId),
              let pIdx = state.players.firstIndex(where: { $0.id == playerId }) else {
            return .failure("Tebi ni treba odvreči kart.")
        }

        let player = state.players[pIdx]
        let required = player.totalResourceCount / 2
        let sanitized = BuildCosts.normalizedHand(cards)
        let givenCount = sanitized.values.reduce(0, +)

        guard givenCount == required else {
            return .failure("Odvreči moraš natanko \(required) kart (izbral si \(givenCount)).")
        }
        guard BuildCosts.hasResources(player.surovine, cost: sanitized) else {
            return .failure("Nimaš dovolj izbranih kart.")
        }

        var next = state
        next.players[pIdx].surovine = BuildCosts.subtractResources(player.surovine, cost: sanitized)
        next.pendingDiscardPlayerIds.remove(playerId)
        next = appendLog(next, "\(player.name) je odvrgel \(required) kart.")

        if next.pendingDiscardPlayerIds.isEmpty {
            next.phase = .PREMIK_ROPARJA
            if let active = next.activePlayer {
                next.buildIntentByPlayer[active.id] = .ROBBER_MOVE
                next = appendLog(next, "\(active.name) naj premakne roparja.")
            }
        }
        return .success(next)
    }

    private func handleMoveRobber(
        _ state: GameState,
        playerId: String,
        tileId: Int,
        victimPlayerId: String?
    ) -> ActionResult {
        guard state.phase == .PREMIK_ROPARJA else {
            return .failure("Roparja lahko premakneš samo v fazi premika roparja.")
        }
        guard let activeIdx = state.players.indices.contains(state.activePlayerIndex) ? state.activePlayerIndex : nil,
              state.players[activeIdx].id == playerId else {
            return .failure("Trenutno nisi na vrsti.")
        }
        guard topology.tiles.indices.contains(tileId) else {
            return .failure("Neveljavno polje.")
        }
        guard tileId != state.robber.tileId else {
            return .failure("Roparja moraš premakniti na drugo polje.")
        }

        var next = state
        next.robber = Robber(tileId: tileId)
        next.buildIntentByPlayer[playerId] = .NONE

        let victims = eligibleRobberVictims(next, tileId: tileId, thiefId: playerId)
        var stealMsg = ""

        if !victims.isEmpty {
            let chosenVictim: PlayerState?
            if let vId = victimPlayerId {
                guard let found = victims.first(where: { $0.id == vId }) else {
                    return .failure("Izbrana tarča nima naselja ob tem polju ali nima kart.")
                }
                chosenVictim = found
            } else {
                chosenVictim = victims.randomElement()
            }

            if let victim = chosenVictim,
               let vIdx = next.players.firstIndex(where: { $0.id == victim.id }) {
                var pool: [ResourceType] = []
                for res in ResourceType.allCases {
                    let count = next.players[vIdx].surovine[res] ?? 0
                    if count > 0 {
                        pool.append(contentsOf: Array(repeating: res, count: count))
                    }
                }
                if let stolen = pool.randomElement() {
                    next.players[vIdx].surovine[stolen, default: 0] -= 1
                    next.players[activeIdx].surovine[stolen, default: 0] += 1
                    stealMsg = " in ukradel 1 karto igralcu \(victim.name)"
                }
            }
        }

        next.phase = .GLAVNA_FAZA
        next = appendLog(next, "\(next.players[activeIdx].name) je premaknil roparja\(stealMsg).")
        return .success(next)
    }

    private func handleBuildRoad(_ state: GameState, playerId: String, edgeId: Int) -> ActionResult {
        guard topology.edges.indices.contains(edgeId) else {
            return .failure("Neveljavna povezava za cesto.")
        }
        guard let active = state.activePlayer, active.id == playerId else {
            return .failure("Trenutno nisi na vrsti.")
        }
        guard !state.roads.contains(where: { $0.edgeId == edgeId }) else {
            return .failure("Na tem mestu že stoji cesta.")
        }

        let currentRoadCount = state.roads.filter { $0.ownerId == playerId }.count
        guard currentRoadCount < BuildCosts.maxRoads else {
            return .failure("Dosegel si omejitev \(BuildCosts.maxRoads) cest.")
        }

        let edge = topology.edges[edgeId]

        if state.phase == .ZACETNA_POSTAVITEV_CESTE {
            guard let settleVertex = state.lastSetupSettlementVertexId else {
                return .failure("Manjka referenca začetnega naselja.")
            }
            guard edge.v1 == settleVertex || edge.v2 == settleVertex else {
                return .failure("Začetna cesta se mora stikati z zadnjim postavljenim naseljem.")
            }

            var next = state
            next.roads.append(Road(edgeId: edgeId, ownerId: playerId))
            next.lastSetupSettlementVertexId = nil
            next.buildIntentByPlayer[playerId] = .NONE
            next = updateRoadLengthsAndAwards(next)
            next.setupStepIndex += 1

            if next.setupStepIndex < next.setupOrderIndices.count {
                next.activePlayerIndex = next.setupOrderIndices[next.setupStepIndex]
                next.phase = .ZACETNA_POSTAVITEV_NASELJA
                let nextPlayer = next.players[next.activePlayerIndex]
                next = appendLog(next, "\(active.name) je postavil začetno cesto. Na vrsti je \(nextPlayer.name).")
            } else {
                next.turnNumber = 1
                next.activePlayerIndex = 0
                next.phase = .MET_KOCK
                next.playedDevCardThisTurn = false
                next.lastDiceRoll = nil
                let first = next.players[0]
                next = appendLog(next, "Začetna postavitev je končana! \(first.name) naj vrže kocki.")
            }
            return .success(next)
        }

        guard state.phase == .GLAVNA_FAZA || state.phase == .GRADNJA_CEST_KARTA else {
            return .failure("Cesto lahko gradiš le v glavni fazi ali s karto Gradnja cest.")
        }

        guard isEdgeConnectedToPlayerNetwork(state, edgeId: edgeId, playerId: playerId) else {
            return .failure("Cesta se mora nadaljevati iz tvoje ceste ali naselja.")
        }

        var next = state
        if state.phase == .GLAVNA_FAZA {
            guard let pIdx = next.players.firstIndex(where: { $0.id == playerId }) else {
                return .failure("Igralec ne obstaja.")
            }
            guard BuildCosts.hasResources(next.players[pIdx].surovine, cost: BuildCosts.road) else {
                return .failure("Nimaš dovolj surovin za cesto (1 les, 1 glina).")
            }
            next.players[pIdx].surovine = BuildCosts.subtractResources(next.players[pIdx].surovine, cost: BuildCosts.road)
        } else {
            next.pendingRoadBuildingRemaining = max(0, next.pendingRoadBuildingRemaining - 1)
            if next.pendingRoadBuildingRemaining == 0 {
                next.phase = .GLAVNA_FAZA
                next.buildIntentByPlayer[playerId] = .NONE
            }
        }

        next.roads.append(Road(edgeId: edgeId, ownerId: playerId))
        if next.phase == .GLAVNA_FAZA {
            next.buildIntentByPlayer[playerId] = .NONE
        }
        next = updateRoadLengthsAndAwards(next)
        next = checkWinner(next)
        next = appendLog(next, "\(active.name) je zgradil cesto.")
        return .success(next)
    }

    private func handleBuildSettlement(_ state: GameState, playerId: String, vertexId: Int) -> ActionResult {
        guard topology.vertices.indices.contains(vertexId) else {
            return .failure("Neveljavno križišče.")
        }
        guard let active = state.activePlayer, active.id == playerId else {
            return .failure("Trenutno nisi na vrsti.")
        }
        guard !state.buildings.contains(where: { $0.vertexId == vertexId }) else {
            return .failure("To križišče je že zasedeno.")
        }

        let adjVertices = topology.vertices[vertexId].adjacentVertexIds
        if state.buildings.contains(where: { adjVertices.contains($0.vertexId) }) {
            return .failure("Preblizu obstoječega naselja (pravilo razdalje).")
        }

        let settlementCount = state.buildings.filter { $0.ownerId == playerId && $0.type == .NASELJE }.count
        guard settlementCount < BuildCosts.maxSettlements else {
            return .failure("Dosegel si omejitev \(BuildCosts.maxSettlements) naselij.")
        }

        if state.phase == .ZACETNA_POSTAVITEV_NASELJA {
            var next = state
            next.buildings.append(Building(vertexId: vertexId, ownerId: playerId, type: .NASELJE))
            if let pIdx = next.players.firstIndex(where: { $0.id == playerId }) {
                next.players[pIdx].publicVictoryPoints += 1
                // Second settlement grants starting resources
                if next.setupStepIndex >= next.players.count {
                    var gains: [ResourceType: Int] = [:]
                    for tId in topology.vertices[vertexId].adjacentTileIds {
                        if let res = next.tiles[tId].type.resource {
                            gains[res, default: 0] += 1
                        }
                    }
                    next.players[pIdx].surovine = BuildCosts.addResources(next.players[pIdx].surovine, delta: gains)
                }
            }
            next.lastSetupSettlementVertexId = vertexId
            next.phase = .ZACETNA_POSTAVITEV_CESTE
            next.buildIntentByPlayer[playerId] = .NONE
            next = appendLog(next, "\(active.name) je postavil začetno naselje. Sedaj postavi cesto.")
            return .success(next)
        }

        guard state.phase == .GLAVNA_FAZA else {
            return .failure("Naselje lahko gradiš le v glavni fazi.")
        }

        let adjEdges = topology.vertices[vertexId].adjacentEdgeIds
        let hasConnectedRoad = state.roads.contains { $0.ownerId == playerId && adjEdges.contains($0.edgeId) }
        guard hasConnectedRoad else {
            return .failure("Naselje mora biti povezano s tvojo cesto.")
        }

        guard let pIdx = state.players.firstIndex(where: { $0.id == playerId }) else {
            return .failure("Igralec ne obstaja.")
        }
        guard BuildCosts.hasResources(state.players[pIdx].surovine, cost: BuildCosts.settlement) else {
            return .failure("Nimaš dovolj surovin za naselje (les, glina, ovce, žito).")
        }

        var next = state
        next.players[pIdx].surovine = BuildCosts.subtractResources(next.players[pIdx].surovine, cost: BuildCosts.settlement)
        next.players[pIdx].publicVictoryPoints += 1
        next.buildings.append(Building(vertexId: vertexId, ownerId: playerId, type: .NASELJE))
        next.buildIntentByPlayer[playerId] = .NONE
        // Building may split an opponent's road
        next = updateRoadLengthsAndAwards(next)
        next = checkWinner(next)
        next = appendLog(next, "\(active.name) je zgradil naselje.")
        return .success(next)
    }

    private func handleUpgradeToCity(_ state: GameState, playerId: String, vertexId: Int) -> ActionResult {
        guard state.phase == .GLAVNA_FAZA else {
            return .failure("Mesto lahko gradiš le v glavni fazi.")
        }
        guard let active = state.activePlayer, active.id == playerId else {
            return .failure("Trenutno nisi na vrsti.")
        }
        guard let bIdx = state.buildings.firstIndex(where: {
            $0.vertexId == vertexId && $0.ownerId == playerId && $0.type == .NASELJE
        }) else {
            return .failure("Izbrati moraš svoje obstoječe naselje.")
        }

        let cityCount = state.buildings.filter { $0.ownerId == playerId && $0.type == .MESTO }.count
        guard cityCount < BuildCosts.maxCities else {
            return .failure("Dosegel si omejitev \(BuildCosts.maxCities) mest.")
        }

        guard let pIdx = state.players.firstIndex(where: { $0.id == playerId }) else {
            return .failure("Igralec ne obstaja.")
        }
        guard BuildCosts.hasResources(state.players[pIdx].surovine, cost: BuildCosts.city) else {
            return .failure("Nimaš dovolj surovin za mesto (2 žita, 3 kamni).")
        }

        var next = state
        next.players[pIdx].surovine = BuildCosts.subtractResources(next.players[pIdx].surovine, cost: BuildCosts.city)
        next.players[pIdx].publicVictoryPoints += 1
        next.buildings[bIdx] = Building(vertexId: vertexId, ownerId: playerId, type: .MESTO)
        next.buildIntentByPlayer[playerId] = .NONE
        next = checkWinner(next)
        next = appendLog(next, "\(active.name) je nadgradil naselje v mesto.")
        return .success(next)
    }

    private func handleBuyDevCard(_ state: GameState, playerId: String) -> ActionResult {
        guard state.phase == .GLAVNA_FAZA else {
            return .failure("Razvojno karto lahko kupiš le v glavni fazi.")
        }
        guard let active = state.activePlayer, active.id == playerId else {
            return .failure("Trenutno nisi na vrsti.")
        }
        guard !state.devCardDeck.isEmpty else {
            return .failure("Kup razvojnih kart je prazen.")
        }
        guard let pIdx = state.players.firstIndex(where: { $0.id == playerId }) else {
            return .failure("Igralec ne obstaja.")
        }
        guard BuildCosts.hasResources(nextHand(state.players[pIdx].surovine), cost: BuildCosts.devCard) else {
            return .failure("Nimaš dovolj surovin (1 ovca, 1 žito, 1 kamen).")
        }

        var next = state
        next.players[pIdx].surovine = BuildCosts.subtractResources(next.players[pIdx].surovine, cost: BuildCosts.devCard)
        let cardType = next.devCardDeck.removeFirst()
        let newCard = DevCardInHand(
            id: UUID().uuidString.prefix(8).lowercased(),
            type: cardType,
            boughtOnTurn: next.turnNumber
        )
        next.players[pIdx].devCards.append(newCard)
        if cardType == .TOCKA_ZMAGE {
            next.players[pIdx].hiddenVictoryPoints += 1
        }
        next = checkWinner(next)
        next = appendLog(next, "\(active.name) je kupil razvojno karto.")
        return .success(next)
    }

    private func handlePlayDevCard(
        _ state: GameState,
        playerId: String,
        cardId: String,
        monopolyResource: ResourceType?,
        yearOfPlentyResources: [ResourceType]
    ) -> ActionResult {
        guard state.phase == .GLAVNA_FAZA else {
            return .failure("Razvojno karto lahko odigraš le v glavni fazi.")
        }
        guard let active = state.activePlayer, active.id == playerId else {
            return .failure("Trenutno nisi na vrsti.")
        }
        guard !state.playedDevCardThisTurn else {
            return .failure("V eni potezi lahko odigraš največ 1 razvojno karto.")
        }
        guard let pIdx = state.players.firstIndex(where: { $0.id == playerId }) else {
            return .failure("Igralec ne obstaja.")
        }
        guard let cardIdx = state.players[pIdx].devCards.firstIndex(where: { $0.id == cardId }) else {
            return .failure("Razvojna karta ni v tvoji roki.")
        }

        let card = state.players[pIdx].devCards[cardIdx]
        guard card.type != .TOCKA_ZMAGE else {
            return .failure("Točka zmage se šteje samodejno in se je ne odigra.")
        }
        guard card.boughtOnTurn < state.turnNumber else {
            return .failure("Karte, kupljene v tej potezi, ne moreš odigrati takoj.")
        }

        var next = state
        next.players[pIdx].devCards.remove(at: cardIdx)
        next.playedDevCardThisTurn = true
        next.buildIntentByPlayer[playerId] = .NONE

        switch card.type {
        case .VITEZ:
            next.players[pIdx].playedKnights += 1
            next = updateLargestArmy(next)
            next = checkWinner(next)
            if next.phase != .KONEC_IGRE {
                next.phase = .PREMIK_ROPARJA
                next.buildIntentByPlayer[playerId] = .ROBBER_MOVE
            }
            next = appendLog(next, "\(active.name) je odigral Viteza.")
            return .success(next)

        case .GRADNJA_CEST:
            let existingRoads = next.roads.filter { $0.ownerId == playerId }.count
            let remainingQuota = max(0, BuildCosts.maxRoads - existingRoads)
            let freeRoads = min(2, remainingQuota)
            if freeRoads > 0 {
                next.phase = .GRADNJA_CEST_KARTA
                next.pendingRoadBuildingRemaining = freeRoads
                next.buildIntentByPlayer[playerId] = .ROAD
            }
            next = appendLog(next, "\(active.name) je odigral karto Gradnja cest.")
            return .success(next)

        case .LETO_OBILJA:
            guard yearOfPlentyResources.count == 2 else {
                return .failure("Za Leto obilja moraš izbrati 2 surovini.")
            }
            var delta: [ResourceType: Int] = [:]
            for r in yearOfPlentyResources {
                delta[r, default: 0] += 1
            }
            next.players[pIdx].surovine = BuildCosts.addResources(next.players[pIdx].surovine, delta: delta)
            next = appendLog(next, "\(active.name) je odigral Leto obilja.")
            return .success(next)

        case .MONOPOL:
            guard let targetRes = monopolyResource else {
                return .failure("Za Monopol moraš izbrati surovino.")
            }
            var stolenTotal = 0
            for idx in next.players.indices where idx != pIdx {
                let amt = next.players[idx].surovine[targetRes] ?? 0
                if amt > 0 {
                    next.players[idx].surovine[targetRes] = 0
                    stolenTotal += amt
                }
            }
            next.players[pIdx].surovine[targetRes, default: 0] += stolenTotal
            next = appendLog(next, "\(active.name) je odigral Monopol na \(targetRes.pluralSl) (+\(stolenTotal)).")
            return .success(next)

        case .TOCKA_ZMAGE:
            return .failure("Točka zmage se ne odigra.")
        }
    }

    private func handleProposeTrade(
        _ state: GameState,
        playerId: String,
        toPlayerId: String?,
        offer: [ResourceType: Int],
        request: [ResourceType: Int]
    ) -> ActionResult {
        guard state.phase == .GLAVNA_FAZA else {
            return .failure("Trgovanje je mogoče samo v glavni fazi.")
        }
        guard let active = state.activePlayer, active.id == playerId else {
            return .failure("Ponudbo za menjavo lahko pošlje le igralec na potezi.")
        }

        let cleanOffer = BuildCosts.normalizedHand(offer).filter { $0.value > 0 }
        let cleanRequest = BuildCosts.normalizedHand(request).filter { $0.value > 0 }
        guard !cleanOffer.isEmpty, !cleanRequest.isEmpty else {
            return .failure("Ponudba in zahteva morata vsebovati vsaj 1 surovino.")
        }
        guard BuildCosts.hasResources(active.surovine, cost: cleanOffer) else {
            return .failure("Nimaš dovolj surovin za to ponudbo.")
        }
        if let targetId = toPlayerId, state.player(byId: targetId) == nil {
            return .failure("Ciljni igralec ne obstaja.")
        }

        var next = state
        let trade = TradeOffer(
            id: UUID().uuidString.prefix(8).lowercased(),
            fromPlayerId: playerId,
            toPlayerId: toPlayerId,
            offer: cleanOffer,
            request: cleanRequest,
            declinedByPlayerIds: []
        )
        next.activeTrades.append(trade)
        next = appendLog(next, "\(active.name) je objavil ponudbo za menjavo.")
        return .success(next)
    }

    private func handleRespondTrade(
        _ state: GameState,
        playerId: String,
        tradeId: String,
        accept: Bool
    ) -> ActionResult {
        guard let tIdx = state.activeTrades.firstIndex(where: { $0.id == tradeId }) else {
            return .failure("Ponudba ne obstaja več.")
        }
        let trade = state.activeTrades[tIdx]
        guard trade.fromPlayerId != playerId else {
            return .failure("Na lastno ponudbo ne moreš odgovoriti.")
        }
        if let targetId = trade.toPlayerId, targetId != playerId {
            return .failure("Ta ponudba ni namenjena tebi.")
        }
        guard let responderIdx = state.players.firstIndex(where: { $0.id == playerId }),
              let proposerIdx = state.players.firstIndex(where: { $0.id == trade.fromPlayerId }) else {
            return .failure("Igralec ne obstaja.")
        }

        var next = state
        if !accept {
            next.activeTrades[tIdx].declinedByPlayerIds.insert(playerId)
            if let targetId = trade.toPlayerId, targetId == playerId {
                next.activeTrades.remove(at: tIdx)
            }
            next = appendLog(next, "\(next.players[responderIdx].name) je zavrnil menjavo.")
            return .success(next)
        }

        let proposer = next.players[proposerIdx]
        let responder = next.players[responderIdx]
        guard BuildCosts.hasResources(proposer.surovine, cost: trade.offer) else {
            return .failure("Ponudnik nima več obljubljenih surovin.")
        }
        guard BuildCosts.hasResources(responder.surovine, cost: trade.request) else {
            return .failure("Nimaš zahtevanih surovin za menjavo.")
        }

        next.players[proposerIdx].surovine = BuildCosts.addResources(
            BuildCosts.subtractResources(proposer.surovine, cost: trade.offer),
            delta: trade.request
        )
        next.players[responderIdx].surovine = BuildCosts.addResources(
            BuildCosts.subtractResources(responder.surovine, cost: trade.request),
            delta: trade.offer
        )
        next.activeTrades.remove(at: tIdx)
        next = appendLog(next, "\(responder.name) je sprejel menjavo igralca \(proposer.name).")
        return .success(next)
    }

    private func handleCancelTrade(_ state: GameState, playerId: String, tradeId: String) -> ActionResult {
        guard let tIdx = state.activeTrades.firstIndex(where: { $0.id == tradeId }) else {
            return .failure("Ponudba ne obstaja več.")
        }
        guard state.activeTrades[tIdx].fromPlayerId == playerId else {
            return .failure("Prekličeš lahko samo svojo ponudbo.")
        }
        var next = state
        next.activeTrades.remove(at: tIdx)
        return .success(next)
    }

    private func handleBankTrade(
        _ state: GameState,
        playerId: String,
        giveResource: ResourceType,
        giveAmount: Int,
        receiveResource: ResourceType
    ) -> ActionResult {
        guard state.phase == .GLAVNA_FAZA else {
            return .failure("Menjava z banko je mogoča samo v glavni fazi.")
        }
        guard let active = state.activePlayer, active.id == playerId else {
            return .failure("Trenutno nisi na vrsti.")
        }
        guard giveResource != receiveResource else {
            return .failure("Izberi različni surovini.")
        }
        let ratios = tradeRatiosForPlayer(state, playerId: playerId)
        let ratio = ratios[giveResource] ?? 4
        guard giveAmount == ratio else {
            return .failure("Za \(giveResource.labelSl) je potrebno razmerje \(ratio):1.")
        }
        guard let pIdx = state.players.firstIndex(where: { $0.id == playerId }) else {
            return .failure("Igralec ne obstaja.")
        }
        guard (state.players[pIdx].surovine[giveResource] ?? 0) >= ratio else {
            return .failure("Nimaš dovolj \(giveResource.pluralSl) (\(ratio)).")
        }

        var next = state
        next.players[pIdx].surovine[giveResource, default: 0] -= ratio
        next.players[pIdx].surovine[receiveResource, default: 0] += 1
        next = appendLog(next, "\(active.name) je zamenjal \(ratio)x \(giveResource.labelSl) za 1x \(receiveResource.labelSl).")
        return .success(next)
    }

    private func handleSelectBuildIntent(_ state: GameState, playerId: String, intent: BuildIntent) -> ActionResult {
        guard state.player(byId: playerId) != nil else {
            return .failure("Igralec ne obstaja.")
        }
        var next = state
        next.buildIntentByPlayer[playerId] = intent
        return .success(next)
    }

    private func handleEndTurn(_ state: GameState, playerId: String) -> ActionResult {
        guard state.phase == .GLAVNA_FAZA else {
            return .failure("Potezo lahko zaključiš samo v glavni fazi.")
        }
        guard let active = state.activePlayer, active.id == playerId else {
            return .failure("Trenutno nisi na vrsti.")
        }

        var next = state
        next.activeTrades.removeAll()
        next.buildIntentByPlayer[playerId] = .NONE
        next.playedDevCardThisTurn = false
        next.activePlayerIndex = (next.activePlayerIndex + 1) % max(1, next.players.count)
        next.turnNumber += 1
        next.phase = .MET_KOCK
        let nextPlayer = next.players[next.activePlayerIndex]
        next = appendLog(next, "\(active.name) je zaključil potezo. Na vrsti je \(nextPlayer.name).")
        return .success(next)
    }

    // MARK: - Topology & Rule Helpers

    func tradeRatiosForPlayer(_ state: GameState, playerId: String) -> [ResourceType: Int] {
        var ratios = Dictionary(uniqueKeysWithValues: ResourceType.allCases.map { ($0, 4) })
        let playerVertices = Set(state.buildings.filter { $0.ownerId == playerId }.map { $0.vertexId })

        for port in state.ports {
            let edge = topology.edges[port.edgeId]
            if playerVertices.contains(edge.v1) || playerVertices.contains(edge.v2) {
                if let spec = port.type.specificResource {
                    ratios[spec] = min(ratios[spec] ?? 4, 2)
                } else {
                    for res in ResourceType.allCases {
                        ratios[res] = min(ratios[res] ?? 4, 3)
                    }
                }
            }
        }
        return ratios
    }

    func eligibleRobberVictims(_ state: GameState, tileId: Int, thiefId: String) -> [PlayerState] {
        guard topology.tiles.indices.contains(tileId) else { return [] }
        let tileVertices = Set(topology.tiles[tileId].vertexIds)
        let ownerIds = Set(
            state.buildings
                .filter { tileVertices.contains($0.vertexId) && $0.ownerId != thiefId }
                .map { $0.ownerId }
        )
        return state.players.filter { ownerIds.contains($0.id) && $0.totalResourceCount > 0 }
    }

    func isEdgeConnectedToPlayerNetwork(_ state: GameState, edgeId: Int, playerId: String) -> Bool {
        let edge = topology.edges[edgeId]
        let endpoints = [edge.v1, edge.v2]

        for vId in endpoints {
            if let b = state.buildings.first(where: { $0.vertexId == vId }) {
                if b.ownerId == playerId {
                    return true
                }
                // Blocked through opponent's building
                continue
            }
            let adjEdges = topology.vertices[vId].adjacentEdgeIds
            if state.roads.contains(where: { $0.ownerId == playerId && $0.edgeId != edgeId && adjEdges.contains($0.edgeId) }) {
                return true
            }
        }
        return false
    }

    private func updateRoadLengthsAndAwards(_ state: GameState) -> GameState {
        var next = state
        for idx in next.players.indices {
            let pId = next.players[idx].id
            next.players[idx].roadLength = LongestRoadCalculator.calculate(
                playerId: pId,
                roads: next.roads,
                buildings: next.buildings,
                topology: topology
            )
        }

        let currentHolder = next.players.first(where: { $0.hasLongestRoad })
        let maxLen = next.players.map { $0.roadLength }.max() ?? 0
        var newHolderId: String? = currentHolder?.id

        if let holder = currentHolder {
            if holder.roadLength < 5 {
                newHolderId = nil
            }
        }
        if maxLen >= 5 {
            let threshold = newHolderId.flatMap { id in next.player(byId: id)?.roadLength } ?? 4
            let challengers = next.players.filter { $0.roadLength > threshold }
            if challengers.count == 1 {
                newHolderId = challengers[0].id
            } else if challengers.count > 1, let top = challengers.max(by: { $0.roadLength < $1.roadLength }) {
                let ties = challengers.filter { $0.roadLength == top.roadLength }
                if ties.count == 1 {
                    newHolderId = top.id
                }
            }
        } else {
            newHolderId = nil
        }

        for idx in next.players.indices {
            let had = next.players[idx].hasLongestRoad
            let shouldHave = (next.players[idx].id == newHolderId)
            if had && !shouldHave {
                next.players[idx].hasLongestRoad = false
                next.players[idx].publicVictoryPoints = max(0, next.players[idx].publicVictoryPoints - 2)
            } else if !had && shouldHave {
                next.players[idx].hasLongestRoad = true
                next.players[idx].publicVictoryPoints += 2
            }
        }
        return next
    }

    private func updateLargestArmy(_ state: GameState) -> GameState {
        var next = state
        let currentHolder = next.players.first(where: { $0.hasLargestArmy })
        let threshold = max(2, currentHolder?.playedKnights ?? 2)
        guard let challenger = next.players.first(where: { $0.playedKnights > threshold }) else {
            return next
        }
        for idx in next.players.indices {
            let had = next.players[idx].hasLargestArmy
            let shouldHave = (next.players[idx].id == challenger.id)
            if had && !shouldHave {
                next.players[idx].hasLargestArmy = false
                next.players[idx].publicVictoryPoints = max(0, next.players[idx].publicVictoryPoints - 2)
            } else if !had && shouldHave {
                next.players[idx].hasLargestArmy = true
                next.players[idx].publicVictoryPoints += 2
            }
        }
        return next
    }

    private func checkWinner(_ state: GameState) -> GameState {
        var next = state
        if let winner = next.players.first(where: { $0.totalVictoryPoints >= 10 }) {
            next.winnerPlayerId = winner.id
            next.phase = .KONEC_IGRE
            next = appendLog(next, "ZMAGA! \(winner.name) je zbral \(winner.totalVictoryPoints) točk!")
        }
        return next
    }

    private func nextHand(_ hand: [ResourceType: Int]) -> [ResourceType: Int] {
        BuildCosts.normalizedHand(hand)
    }

    private func appendLog(_ state: GameState, _ entry: String) -> GameState {
        var next = state
        next.log.append(entry)
        if next.log.count > 25 {
            next.log.removeFirst(next.log.count - 25)
        }
        return next
    }
}
