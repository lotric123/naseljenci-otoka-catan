import Foundation

enum ClientCommand: Codable, Equatable {
    case joinGame(playerName: String, preferredSeat: SeatPosition? = nil, preferredColor: PlayerColor? = nil)
    case rollDice(playerId: String)
    case discardCards(playerId: String, cards: [ResourceType: Int])
    case moveRobber(playerId: String, tileId: Int, victimPlayerId: String? = nil)
    case buildRoad(playerId: String, edgeId: Int)
    case buildSettlement(playerId: String, vertexId: Int)
    case upgradeToCity(playerId: String, vertexId: Int)
    case buyDevCard(playerId: String)
    case playDevCard(
        playerId: String,
        cardId: String,
        monopolyResource: ResourceType? = nil,
        yearOfPlentyResources: [ResourceType] = []
    )
    case proposeTrade(
        playerId: String,
        toPlayerId: String? = nil,
        offer: [ResourceType: Int],
        request: [ResourceType: Int]
    )
    case respondTrade(playerId: String, tradeId: String, accept: Bool)
    case cancelTrade(playerId: String, tradeId: String)
    case bankTrade(
        playerId: String,
        giveResource: ResourceType,
        giveAmount: Int,
        receiveResource: ResourceType
    )
    case selectBuildIntent(playerId: String, intent: BuildIntent)
    case endTurn(playerId: String)

    private enum CodingKeys: String, CodingKey {
        case type
        case playerName, preferredSeat, preferredColor
        case playerId, cards, tileId, victimPlayerId
        case edgeId, vertexId
        case cardId, monopolyResource, yearOfPlentyResources
        case toPlayerId, offer, request, tradeId, accept
        case giveResource, giveAmount, receiveResource
        case intent
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let type = try c.decode(String.self, forKey: .type)
        switch type {
        case "JoinGame":
            self = .joinGame(
                playerName: try c.decode(String.self, forKey: .playerName),
                preferredSeat: try c.decodeIfPresent(SeatPosition.self, forKey: .preferredSeat),
                preferredColor: try c.decodeIfPresent(PlayerColor.self, forKey: .preferredColor)
            )
        case "RollDice":
            self = .rollDice(playerId: try c.decode(String.self, forKey: .playerId))
        case "DiscardCards":
            self = .discardCards(
                playerId: try c.decode(String.self, forKey: .playerId),
                cards: try c.decode([ResourceType: Int].self, forKey: .cards)
            )
        case "MoveRobber":
            self = .moveRobber(
                playerId: try c.decode(String.self, forKey: .playerId),
                tileId: try c.decode(Int.self, forKey: .tileId),
                victimPlayerId: try c.decodeIfPresent(String.self, forKey: .victimPlayerId)
            )
        case "BuildRoad":
            self = .buildRoad(
                playerId: try c.decode(String.self, forKey: .playerId),
                edgeId: try c.decode(Int.self, forKey: .edgeId)
            )
        case "BuildSettlement":
            self = .buildSettlement(
                playerId: try c.decode(String.self, forKey: .playerId),
                vertexId: try c.decode(Int.self, forKey: .vertexId)
            )
        case "UpgradeToCity":
            self = .upgradeToCity(
                playerId: try c.decode(String.self, forKey: .playerId),
                vertexId: try c.decode(Int.self, forKey: .vertexId)
            )
        case "BuyDevCard":
            self = .buyDevCard(playerId: try c.decode(String.self, forKey: .playerId))
        case "PlayDevCard":
            self = .playDevCard(
                playerId: try c.decode(String.self, forKey: .playerId),
                cardId: try c.decode(String.self, forKey: .cardId),
                monopolyResource: try c.decodeIfPresent(ResourceType.self, forKey: .monopolyResource),
                yearOfPlentyResources: try c.decodeIfPresent([ResourceType].self, forKey: .yearOfPlentyResources) ?? []
            )
        case "ProposeTrade":
            self = .proposeTrade(
                playerId: try c.decode(String.self, forKey: .playerId),
                toPlayerId: try c.decodeIfPresent(String.self, forKey: .toPlayerId),
                offer: try c.decode([ResourceType: Int].self, forKey: .offer),
                request: try c.decode([ResourceType: Int].self, forKey: .request)
            )
        case "RespondTrade":
            self = .respondTrade(
                playerId: try c.decode(String.self, forKey: .playerId),
                tradeId: try c.decode(String.self, forKey: .tradeId),
                accept: try c.decode(Bool.self, forKey: .accept)
            )
        case "CancelTrade":
            self = .cancelTrade(
                playerId: try c.decode(String.self, forKey: .playerId),
                tradeId: try c.decode(String.self, forKey: .tradeId)
            )
        case "BankTrade":
            self = .bankTrade(
                playerId: try c.decode(String.self, forKey: .playerId),
                giveResource: try c.decode(ResourceType.self, forKey: .giveResource),
                giveAmount: try c.decode(Int.self, forKey: .giveAmount),
                receiveResource: try c.decode(ResourceType.self, forKey: .receiveResource)
            )
        case "SelectBuildIntent":
            self = .selectBuildIntent(
                playerId: try c.decode(String.self, forKey: .playerId),
                intent: try c.decode(BuildIntent.self, forKey: .intent)
            )
        case "EndTurn":
            self = .endTurn(playerId: try c.decode(String.self, forKey: .playerId))
        default:
            throw DecodingError.dataCorruptedError(
                forKey: .type,
                in: c,
                debugDescription: "Unknown ClientCommand type: \(type)"
            )
        }
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        switch self {
        case let .joinGame(playerName, preferredSeat, preferredColor):
            try c.encode("JoinGame", forKey: .type)
            try c.encode(playerName, forKey: .playerName)
            try c.encodeIfPresent(preferredSeat, forKey: .preferredSeat)
            try c.encodeIfPresent(preferredColor, forKey: .preferredColor)
        case let .rollDice(playerId):
            try c.encode("RollDice", forKey: .type)
            try c.encode(playerId, forKey: .playerId)
        case let .discardCards(playerId, cards):
            try c.encode("DiscardCards", forKey: .type)
            try c.encode(playerId, forKey: .playerId)
            try c.encode(cards, forKey: .cards)
        case let .moveRobber(playerId, tileId, victimPlayerId):
            try c.encode("MoveRobber", forKey: .type)
            try c.encode(playerId, forKey: .playerId)
            try c.encode(tileId, forKey: .tileId)
            try c.encodeIfPresent(victimPlayerId, forKey: .victimPlayerId)
        case let .buildRoad(playerId, edgeId):
            try c.encode("BuildRoad", forKey: .type)
            try c.encode(playerId, forKey: .playerId)
            try c.encode(edgeId, forKey: .edgeId)
        case let .buildSettlement(playerId, vertexId):
            try c.encode("BuildSettlement", forKey: .type)
            try c.encode(playerId, forKey: .playerId)
            try c.encode(vertexId, forKey: .vertexId)
        case let .upgradeToCity(playerId, vertexId):
            try c.encode("UpgradeToCity", forKey: .type)
            try c.encode(playerId, forKey: .playerId)
            try c.encode(vertexId, forKey: .vertexId)
        case let .buyDevCard(playerId):
            try c.encode("BuyDevCard", forKey: .type)
            try c.encode(playerId, forKey: .playerId)
        case let .playDevCard(playerId, cardId, monopolyResource, yearOfPlentyResources):
            try c.encode("PlayDevCard", forKey: .type)
            try c.encode(playerId, forKey: .playerId)
            try c.encode(cardId, forKey: .cardId)
            try c.encodeIfPresent(monopolyResource, forKey: .monopolyResource)
            try c.encode(yearOfPlentyResources, forKey: .yearOfPlentyResources)
        case let .proposeTrade(playerId, toPlayerId, offer, request):
            try c.encode("ProposeTrade", forKey: .type)
            try c.encode(playerId, forKey: .playerId)
            try c.encodeIfPresent(toPlayerId, forKey: .toPlayerId)
            try c.encode(offer, forKey: .offer)
            try c.encode(request, forKey: .request)
        case let .respondTrade(playerId, tradeId, accept):
            try c.encode("RespondTrade", forKey: .type)
            try c.encode(playerId, forKey: .playerId)
            try c.encode(tradeId, forKey: .tradeId)
            try c.encode(accept, forKey: .accept)
        case let .cancelTrade(playerId, tradeId):
            try c.encode("CancelTrade", forKey: .type)
            try c.encode(playerId, forKey: .playerId)
            try c.encode(tradeId, forKey: .tradeId)
        case let .bankTrade(playerId, giveResource, giveAmount, receiveResource):
            try c.encode("BankTrade", forKey: .type)
            try c.encode(playerId, forKey: .playerId)
            try c.encode(giveResource, forKey: .giveResource)
            try c.encode(giveAmount, forKey: .giveAmount)
            try c.encode(receiveResource, forKey: .receiveResource)
        case let .selectBuildIntent(playerId, intent):
            try c.encode("SelectBuildIntent", forKey: .type)
            try c.encode(playerId, forKey: .playerId)
            try c.encode(intent, forKey: .intent)
        case let .endTurn(playerId):
            try c.encode("EndTurn", forKey: .type)
            try c.encode(playerId, forKey: .playerId)
        }
    }
}

struct PublicPlayerSummary: Codable, Equatable, Identifiable {
    let id: String
    let name: String
    let color: PlayerColor
    let seat: SeatPosition
    let isBot: Bool
    let isConnected: Bool
    let resourceCount: Int
    let devCardCount: Int
    let playedKnights: Int
    let roadLength: Int
    let hasLongestRoad: Bool
    let hasLargestArmy: Bool
    let publicVictoryPoints: Int
}

struct PublicGameState: Codable, Equatable {
    let gameId: String
    let phase: GamePhase
    let turnNumber: Int
    let activePlayerId: String?
    let players: [PublicPlayerSummary]
    let tiles: [Tile]
    let ports: [Port]
    let roads: [Road]
    let buildings: [Building]
    let robber: Robber
    let devCardDeckCount: Int
    let lastDiceRoll: DiceRoll?
    let pendingDiscardPlayerIds: Set<String>
    let pendingRoadBuildingRemaining: Int
    let activeTrades: [TradeOffer]
    let buildIntentByPlayer: [String: BuildIntent]
    let winnerPlayerId: String?
    let log: [String]
}

struct PrivatePlayerState: Codable, Equatable {
    let playerId: String
    let surovine: [ResourceType: Int]
    let devCards: [DevCardInHand]
    let playedKnights: Int
    let totalVictoryPoints: Int
    let canPlayDevCard: Bool
    let mustDiscardCount: Int
    let tradeRatios: [ResourceType: Int]
    let incomingTrades: [TradeOffer]
}

enum ServerMessage: Codable, Equatable {
    case joinAccepted(playerId: String, playerName: String, color: PlayerColor, seat: SeatPosition)
    case publicBoardUpdate(state: PublicGameState)
    case privateHandUpdate(state: PrivatePlayerState)
    case actionError(message: String)

    private enum CodingKeys: String, CodingKey {
        case type
        case playerId, playerName, color, seat
        case state
        case message
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let type = try c.decode(String.self, forKey: .type)
        switch type {
        case "JoinAccepted":
            self = .joinAccepted(
                playerId: try c.decode(String.self, forKey: .playerId),
                playerName: try c.decode(String.self, forKey: .playerName),
                color: try c.decode(PlayerColor.self, forKey: .color),
                seat: try c.decode(SeatPosition.self, forKey: .seat)
            )
        case "PublicBoardUpdate":
            self = .publicBoardUpdate(state: try c.decode(PublicGameState.self, forKey: .state))
        case "PrivateHandUpdate":
            self = .privateHandUpdate(state: try c.decode(PrivatePlayerState.self, forKey: .state))
        case "ActionError":
            self = .actionError(message: try c.decode(String.self, forKey: .message))
        default:
            throw DecodingError.dataCorruptedError(
                forKey: .type,
                in: c,
                debugDescription: "Unknown ServerMessage type: \(type)"
            )
        }
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        switch self {
        case let .joinAccepted(playerId, playerName, color, seat):
            try c.encode("JoinAccepted", forKey: .type)
            try c.encode(playerId, forKey: .playerId)
            try c.encode(playerName, forKey: .playerName)
            try c.encode(color, forKey: .color)
            try c.encode(seat, forKey: .seat)
        case let .publicBoardUpdate(state):
            try c.encode("PublicBoardUpdate", forKey: .type)
            try c.encode(state, forKey: .state)
        case let .privateHandUpdate(state):
            try c.encode("PrivateHandUpdate", forKey: .type)
            try c.encode(state, forKey: .state)
        case let .actionError(message):
            try c.encode("ActionError", forKey: .type)
            try c.encode(message, forKey: .message)
        }
    }
}

enum WireJson {
    static let encoder: JSONEncoder = {
        let enc = JSONEncoder()
        return enc
    }()

    static let decoder: JSONDecoder = {
        let dec = JSONDecoder()
        return dec
    }()
}

enum StateProjector {
    static func toPublic(_ state: GameState) -> PublicGameState {
        PublicGameState(
            gameId: state.gameId,
            phase: state.phase,
            turnNumber: state.turnNumber,
            activePlayerId: state.activePlayer?.id,
            players: state.players.map { p in
                PublicPlayerSummary(
                    id: p.id,
                    name: p.name,
                    color: p.color,
                    seat: p.seat,
                    isBot: p.isBot,
                    isConnected: p.isConnected,
                    resourceCount: p.totalResourceCount,
                    devCardCount: p.devCards.count,
                    playedKnights: p.playedKnights,
                    roadLength: p.roadLength,
                    hasLongestRoad: p.hasLongestRoad,
                    hasLargestArmy: p.hasLargestArmy,
                    publicVictoryPoints: p.publicVictoryPoints
                )
            },
            tiles: state.tiles,
            ports: state.ports,
            roads: state.roads,
            buildings: state.buildings,
            robber: state.robber,
            devCardDeckCount: state.devCardDeck.count,
            lastDiceRoll: state.lastDiceRoll,
            pendingDiscardPlayerIds: state.pendingDiscardPlayerIds,
            pendingRoadBuildingRemaining: state.pendingRoadBuildingRemaining,
            activeTrades: state.activeTrades,
            buildIntentByPlayer: state.buildIntentByPlayer,
            winnerPlayerId: state.winnerPlayerId,
            log: state.log
        )
    }

    static func toPrivate(_ state: GameState, playerId: String) -> PrivatePlayerState? {
        guard let player = state.player(byId: playerId) else { return nil }
        let isMyTurn = state.activePlayer?.id == playerId
        let mustDiscard = state.phase == .CAKANJE_NA_ODLAGANJE && state.pendingDiscardPlayerIds.contains(playerId)
        let discardCount = mustDiscard ? (player.totalResourceCount / 2) : 0
        let canPlayDev = isMyTurn &&
            state.phase == .GLAVNA_FAZA &&
            !state.playedDevCardThisTurn &&
            player.devCards.contains { $0.type != .TOCKA_ZMAGE && $0.boughtOnTurn < state.turnNumber }
        let incoming = state.activeTrades.filter { trade in
            trade.fromPlayerId != playerId &&
            (trade.toPlayerId == nil || trade.toPlayerId == playerId) &&
            !trade.declinedByPlayerIds.contains(playerId)
        }

        return PrivatePlayerState(
            playerId: playerId,
            surovine: player.surovine,
            devCards: player.devCards,
            playedKnights: player.playedKnights,
            totalVictoryPoints: player.totalVictoryPoints,
            canPlayDevCard: canPlayDev,
            mustDiscardCount: discardCount,
            tradeRatios: GameEngine.shared.tradeRatiosForPlayer(state, playerId: playerId),
            incomingTrades: incoming
        )
    }
}
