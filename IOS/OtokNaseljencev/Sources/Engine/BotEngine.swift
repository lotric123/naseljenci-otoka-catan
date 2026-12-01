import Foundation

final class BotEngine {
    static let shared = BotEngine()
    private let topology = BoardTopology.shared
    private let engine = GameEngine.shared

    private init() {}

    func decideNextCommand(state: GameState) -> ClientCommand? {
        if state.phase == .CAKANJE_NA_ODLAGANJE {
            if let botToDiscard = state.players.first(where: { $0.isBot && state.pendingDiscardPlayerIds.contains($0.id) }) {
                return .discardCards(playerId: botToDiscard.id, cards: pickCardsToDiscard(botToDiscard))
            }
            return nil
        }

        // Handle pending player trade targeted at a bot or open trade
        if let openTrade = state.activeTrades.first {
            for player in state.players where player.isBot && player.id != openTrade.fromPlayerId {
                if let targetId = openTrade.toPlayerId, targetId != player.id { continue }
                if openTrade.declinedByPlayerIds.contains(player.id) { continue }
                let accept = shouldBotAcceptTrade(bot: player, trade: openTrade)
                return .respondTrade(playerId: player.id, tradeId: openTrade.id, accept: accept)
            }
        }

        guard let active = state.activePlayer, active.isBot else {
            return nil
        }

        switch state.phase {
        case .ZACETNA_POSTAVITEV_NASELJA:
            if let vId = pickSetupSettlementVertex(state: state, bot: active) {
                return .buildSettlement(playerId: active.id, vertexId: vId)
            }
            return nil

        case .ZACETNA_POSTAVITEV_CESTE:
            if let eId = pickSetupRoadEdge(state: state, bot: active) {
                return .buildRoad(playerId: active.id, edgeId: eId)
            }
            return nil

        case .MET_KOCK:
            return .rollDice(playerId: active.id)

        case .PREMIK_ROPARJA:
            return decideRobberMove(state: state, bot: active)

        case .GRADNJA_CEST_KARTA:
            if let eId = pickBestRoadEdge(state: state, bot: active) {
                return .buildRoad(playerId: active.id, edgeId: eId)
            }
            return .endTurn(playerId: active.id)

        case .GLAVNA_FAZA:
            return decideMainPhaseCommand(state: state, bot: active)

        case .LOBBY, .CAKANJE_NA_ODLAGANJE, .KONEC_IGRE:
            return nil
        }
    }

    private func pickCardsToDiscard(_ player: PlayerState) -> [ResourceType: Int] {
        var remaining = player.totalResourceCount / 2
        var toDiscard = Dictionary(uniqueKeysWithValues: ResourceType.allCases.map { ($0, 0) })
        let sortedResources = ResourceType.allCases.sorted {
            (player.surovine[$0] ?? 0) > (player.surovine[$1] ?? 0)
        }
        while remaining > 0 {
            var progressed = false
            for res in sortedResources {
                let held = player.surovine[res] ?? 0
                let already = toDiscard[res] ?? 0
                if held - already > 0 {
                    toDiscard[res] = already + 1
                    remaining -= 1
                    progressed = true
                    if remaining == 0 { break }
                }
            }
            if !progressed { break }
        }
        return toDiscard
    }

    private func shouldBotAcceptTrade(bot: PlayerState, trade: TradeOffer) -> Bool {
        guard BuildCosts.hasResources(bot.surovine, cost: trade.request) else { return false }
        let giveTotal = trade.request.values.reduce(0, +)
        let getTotal = trade.offer.values.reduce(0, +)
        switch bot.botDifficulty {
        case .LAHKA:
            return getTotal >= giveTotal
        case .SREDNJA:
            return getTotal > giveTotal
        case .TEZKA:
            return getTotal >= giveTotal + 1 && giveTotal <= 2
        }
    }

    private func pickSetupSettlementVertex(state: GameState, bot: PlayerState) -> Int? {
        let validVertices = topology.vertices.map { $0.id }.filter { isValidSettlementVertex(state: state, vertexId: $0) }
        guard !validVertices.isEmpty else { return nil }

        if bot.botDifficulty == .LAHKA {
            return validVertices.randomElement()
        }

        return validVertices.max { a, b in
            scoreVertex(state: state, vertexId: a, bot: bot) < scoreVertex(state: state, vertexId: b, bot: bot)
        }
    }

    private func pickSetupRoadEdge(state: GameState, bot: PlayerState) -> Int? {
        guard let vId = state.lastSetupSettlementVertexId else { return nil }
        let candidates = topology.vertices[vId].adjacentEdgeIds.filter { eId in
            !state.roads.contains { $0.edgeId == eId }
        }
        guard !candidates.isEmpty else { return nil }

        if bot.botDifficulty == .LAHKA {
            return candidates.randomElement()
        }
        return candidates.max { a, b in
            scoreEdge(state: state, edgeId: a, bot: bot) < scoreEdge(state: state, edgeId: b, bot: bot)
        }
    }

    private func decideRobberMove(state: GameState, bot: PlayerState) -> ClientCommand {
        let candidateTiles = state.tiles.filter { $0.id != state.robber.tileId }
        let bestTile = candidateTiles.max { tA, tB in
            scoreRobberTile(state: state, tile: tA, botId: bot.id) < scoreRobberTile(state: state, tile: tB, botId: bot.id)
        } ?? candidateTiles.first!

        let victims = engine.eligibleRobberVictims(state, tileId: bestTile.id, thiefId: bot.id)
        let chosenVictim = victims.max { $0.totalVictoryPoints < $1.totalVictoryPoints }?.id
        return .moveRobber(playerId: bot.id, tileId: bestTile.id, victimPlayerId: chosenVictim)
    }

    private func decideMainPhaseCommand(state: GameState, bot: PlayerState) -> ClientCommand {
        // 1. Upgrade city if affordable
        let cityCount = state.buildings.filter { $0.ownerId == bot.id && $0.type == .MESTO }.count
        if cityCount < BuildCosts.maxCities,
           BuildCosts.hasResources(bot.surovine, cost: BuildCosts.city),
           let settlement = state.buildings
            .filter({ $0.ownerId == bot.id && $0.type == .NASELJE })
            .max(by: { scoreVertex(state: state, vertexId: $0.vertexId, bot: bot) < scoreVertex(state: state, vertexId: $1.vertexId, bot: bot) }) {
            return .upgradeToCity(playerId: bot.id, vertexId: settlement.vertexId)
        }

        // 2. Build settlement if affordable and valid spot exists
        let settlementCount = state.buildings.filter { $0.ownerId == bot.id && $0.type == .NASELJE }.count
        if settlementCount < BuildCosts.maxSettlements,
           BuildCosts.hasResources(bot.surovine, cost: BuildCosts.settlement),
           let vId = pickExpandSettlementVertex(state: state, bot: bot) {
            return .buildSettlement(playerId: bot.id, vertexId: vId)
        }

        // 3. Play dev card if helpful
        if !state.playedDevCardThisTurn, bot.botDifficulty != .LAHKA {
            if let knight = bot.devCards.first(where: { $0.type == .VITEZ && $0.boughtOnTurn < state.turnNumber }) {
                return .playDevCard(playerId: bot.id, cardId: knight.id, monopolyResource: nil, yearOfPlentyResources: [])
            }
            if let rb = bot.devCards.first(where: { $0.type == .GRADNJA_CEST && $0.boughtOnTurn < state.turnNumber }),
               pickBestRoadEdge(state: state, bot: bot) != nil {
                return .playDevCard(playerId: bot.id, cardId: rb.id, monopolyResource: nil, yearOfPlentyResources: [])
            }
            if let yop = bot.devCards.first(where: { $0.type == .LETO_OBILJA && $0.boughtOnTurn < state.turnNumber }) {
                let scarce = ResourceType.allCases.sorted { (bot.surovine[$0] ?? 0) < (bot.surovine[$1] ?? 0) }
                return .playDevCard(playerId: bot.id, cardId: yop.id, monopolyResource: nil, yearOfPlentyResources: [scarce[0], scarce[1]])
            }
        }

        // 4. Buy dev card if affordable
        if !state.devCardDeck.isEmpty,
           BuildCosts.hasResources(bot.surovine, cost: BuildCosts.devCard),
           bot.botDifficulty != .LAHKA || Bool.random() {
            return .buyDevCard(playerId: bot.id)
        }

        // 5. Build road if affordable and useful (or bot has >6 cards)
        let roadCount = state.roads.filter { $0.ownerId == bot.id }.count
        if roadCount < BuildCosts.maxRoads,
           BuildCosts.hasResources(bot.surovine, cost: BuildCosts.road),
           (bot.totalResourceCount > 5 || pickExpandSettlementVertex(state: state, bot: bot) == nil),
           let eId = pickBestRoadEdge(state: state, bot: bot) {
            return .buildRoad(playerId: bot.id, edgeId: eId)
        }

        // 6. Bank trade if over 7 cards or missing a needed resource
        if let tradeCmd = decideBankTrade(state: state, bot: bot) {
            return tradeCmd
        }

        return .endTurn(playerId: bot.id)
    }

    private func decideBankTrade(state: GameState, bot: PlayerState) -> ClientCommand? {
        let ratios = engine.tradeRatiosForPlayer(state, playerId: bot.id)
        guard let giveRes = ResourceType.allCases.first(where: { (bot.surovine[$0] ?? 0) >= (ratios[$0] ?? 4) + 1 }),
              let needRes = ResourceType.allCases
                .filter({ $0 != giveRes })
                .min(by: { (bot.surovine[$0] ?? 0) < (bot.surovine[$1] ?? 0) }) else {
            return nil
        }
        if bot.totalResourceCount >= 7 || (bot.surovine[needRes] ?? 0) == 0 {
            return .bankTrade(
                playerId: bot.id,
                giveResource: giveRes,
                giveAmount: ratios[giveRes] ?? 4,
                receiveResource: needRes
            )
        }
        return nil
    }

    private func pickExpandSettlementVertex(state: GameState, bot: PlayerState) -> Int? {
        let candidates = topology.vertices.map { $0.id }.filter { vId in
            guard isValidSettlementVertex(state: state, vertexId: vId) else { return false }
            let adjEdges = topology.vertices[vId].adjacentEdgeIds
            return state.roads.contains { $0.ownerId == bot.id && adjEdges.contains($0.edgeId) }
        }
        return candidates.max { scoreVertex(state: state, vertexId: $0, bot: bot) < scoreVertex(state: state, vertexId: $1, bot: bot) }
    }

    private func pickBestRoadEdge(state: GameState, bot: PlayerState) -> Int? {
        let candidates = topology.edges.map { $0.id }.filter { eId in
            !state.roads.contains { $0.edgeId == eId } &&
            engine.isEdgeConnectedToPlayerNetwork(state, edgeId: eId, playerId: bot.id)
        }
        guard !candidates.isEmpty else { return nil }
        if bot.botDifficulty == .LAHKA {
            return candidates.randomElement()
        }
        return candidates.max { scoreEdge(state: state, edgeId: $0, bot: bot) < scoreEdge(state: state, edgeId: $1, bot: bot) }
    }

    private func isValidSettlementVertex(state: GameState, vertexId: Int) -> Bool {
        if state.buildings.contains(where: { $0.vertexId == vertexId }) {
            return false
        }
        let adj = topology.vertices[vertexId].adjacentVertexIds
        return !state.buildings.contains { adj.contains($0.vertexId) }
    }

    private func scoreVertex(state: GameState, vertexId: Int, bot: PlayerState) -> Double {
        var score = 0.0
        var seenTypes: Set<TileType> = []
        for tId in topology.vertices[vertexId].adjacentTileIds {
            let tile = state.tiles[tId]
            if let tok = tile.numberToken {
                score += Double(6 - abs(7 - tok))
            }
            if tile.type != .PUSCAVA {
                seenTypes.insert(tile.type)
            }
        }
        if bot.botDifficulty == .TEZKA {
            score += Double(seenTypes.count) * 1.5
        }
        return score
    }

    private func scoreEdge(state: GameState, edgeId: Int, bot: PlayerState) -> Double {
        let edge = topology.edges[edgeId]
        return max(
            isValidSettlementVertex(state: state, vertexId: edge.v1) ? scoreVertex(state: state, vertexId: edge.v1, bot: bot) : 0.0,
            isValidSettlementVertex(state: state, vertexId: edge.v2) ? scoreVertex(state: state, vertexId: edge.v2, bot: bot) : 0.0
        )
    }

    private func scoreRobberTile(state: GameState, tile: Tile, botId: String) -> Double {
        let tileVertices = Set(topology.tiles[tile.id].vertexIds)
        var score = 0.0
        for b in state.buildings where tileVertices.contains(b.vertexId) {
            let weight = Double(b.type == .MESTO ? 2 : 1)
            if b.ownerId == botId {
                score -= weight * 10.0
            } else {
                let opponentVP = state.player(byId: b.ownerId)?.totalVictoryPoints ?? 0
                score += weight * (3.0 + Double(opponentVP))
            }
        }
        if let tok = tile.numberToken {
            score += Double(6 - abs(7 - tok)) * 0.5
        }
        return score
    }
}
