import Foundation

enum ResourceType: String, CaseIterable, Codable, Hashable, CodingKeyRepresentable {
    case LES
    case GLINA
    case VOLNA
    case ZITO
    case RUDA

    var labelSl: String {
        switch self {
        case .LES: return "Les"
        case .GLINA: return "Glina"
        case .VOLNA: return "Ovce"
        case .ZITO: return "Žito"
        case .RUDA: return "Kamen"
        }
    }

    var pluralSl: String {
        switch self {
        case .LES: return "les"
        case .GLINA: return "glino"
        case .VOLNA: return "ovce"
        case .ZITO: return "žito"
        case .RUDA: return "kamen"
        }
    }
}

enum TileType: String, CaseIterable, Codable, Hashable {
    case GOZD
    case HRIB
    case PASNIK
    case NJIVA
    case GORA
    case PUSCAVA

    var labelSl: String {
        switch self {
        case .GOZD: return "Gozd"
        case .HRIB: return "Hribi"
        case .PASNIK: return "Pašnik"
        case .NJIVA: return "Polja"
        case .GORA: return "Gore"
        case .PUSCAVA: return "Puščava"
        }
    }

    var resource: ResourceType? {
        switch self {
        case .GOZD: return .LES
        case .HRIB: return .GLINA
        case .PASNIK: return .VOLNA
        case .NJIVA: return .ZITO
        case .GORA: return .RUDA
        case .PUSCAVA: return nil
        }
    }
}

struct HexCoord: Codable, Hashable {
    let q: Int
    let r: Int

    static let sqrt3: Double = 1.7320508075688772

    func toPixel(size: Double = 1.0) -> (Double, Double) {
        let x = Self.sqrt3 * (Double(q) + Double(r) / 2.0) * size
        let y = 1.5 * Double(r) * size
        return (x, y)
    }

    static func cornerOffset(index: Int, size: Double = 1.0) -> (Double, Double) {
        let angleDeg = 60.0 * Double(index) - 30.0
        let angleRad = angleDeg * .pi / 180.0
        return (size * cos(angleRad), size * sin(angleRad))
    }
}

enum PortType: String, CaseIterable, Codable, Hashable {
    case TRI_ZA_ENO
    case LES_2_1
    case GLINA_2_1
    case VOLNA_2_1
    case ZITO_2_1
    case RUDA_2_1

    var specificResource: ResourceType? {
        switch self {
        case .TRI_ZA_ENO: return nil
        case .LES_2_1: return .LES
        case .GLINA_2_1: return .GLINA
        case .VOLNA_2_1: return .VOLNA
        case .ZITO_2_1: return .ZITO
        case .RUDA_2_1: return .RUDA
        }
    }

    var labelSl: String {
        switch self {
        case .TRI_ZA_ENO: return "3:1"
        case .LES_2_1: return "2:1 Les"
        case .GLINA_2_1: return "2:1 Glina"
        case .VOLNA_2_1: return "2:1 Ovce"
        case .ZITO_2_1: return "2:1 Žito"
        case .RUDA_2_1: return "2:1 Kamen"
        }
    }
}

struct Port: Codable, Hashable {
    let edgeId: Int
    let type: PortType
}

struct Tile: Codable, Hashable, Identifiable {
    let id: Int
    let coord: HexCoord
    let type: TileType
    let numberToken: Int?
}

struct Road: Codable, Hashable {
    let edgeId: Int
    let ownerId: String
}

enum BuildingType: String, Codable, Hashable {
    case NASELJE
    case MESTO
}

struct Building: Codable, Hashable {
    let vertexId: Int
    let ownerId: String
    let type: BuildingType
}

struct Robber: Codable, Hashable {
    let tileId: Int
}

enum DevCardType: String, CaseIterable, Codable, Hashable {
    case VITEZ
    case GRADNJA_CEST
    case LETO_OBILJA
    case MONOPOL
    case TOCKA_ZMAGE

    var labelSl: String {
        switch self {
        case .VITEZ: return "Vitez"
        case .GRADNJA_CEST: return "Gradnja cest"
        case .LETO_OBILJA: return "Leto obilja"
        case .MONOPOL: return "Monopol"
        case .TOCKA_ZMAGE: return "Točka zmage"
        }
    }

    var descriptionSl: String {
        switch self {
        case .VITEZ: return "Premakne roparja na drugo polje in ukrade 1 naključno surovino igralcu ob polju."
        case .GRADNJA_CEST: return "Brezplačno zgradi 2 cesti."
        case .LETO_OBILJA: return "Izberi kateri koli 2 surovini iz banke."
        case .MONOPOL: return "Izberi 1 vrsto surovine; vsi igralci ti morajo izročiti vse karte te vrste."
        case .TOCKA_ZMAGE: return "+1 skrita točka zmage (takoj prišteta ob dosegu 10 točk)."
        }
    }
}

struct DevCardInHand: Codable, Hashable, Identifiable {
    let id: String
    let type: DevCardType
    let boughtOnTurn: Int
}

enum PlayerColor: String, CaseIterable, Codable, Hashable {
    case RDECA
    case MODRA
    case ORANZNA
    case ZELENA

    var labelSl: String {
        switch self {
        case .RDECA: return "Rdeča"
        case .MODRA: return "Modra"
        case .ORANZNA: return "Oranžna"
        case .ZELENA: return "Bela"
        }
    }

    var colorHex: UInt32 {
        switch self {
        case .RDECA: return 0xFFE53935
        case .MODRA: return 0xFF1E88E5
        case .ORANZNA: return 0xFFFB8C00
        case .ZELENA: return 0xFFECEFF1
        }
    }
}

enum SeatPosition: String, CaseIterable, Codable, Hashable {
    case SPODAJ
    case LEVO
    case ZGORAJ
    case DESNO

    var rotationDegrees: Double {
        switch self {
        case .SPODAJ: return 0.0
        case .LEVO: return 90.0
        case .ZGORAJ: return 180.0
        case .DESNO: return 270.0
        }
    }

    var labelSl: String {
        switch self {
        case .SPODAJ: return "Spodaj"
        case .LEVO: return "Levo"
        case .ZGORAJ: return "Zgoraj"
        case .DESNO: return "Desno"
        }
    }
}

enum BotDifficulty: String, CaseIterable, Codable, Hashable {
    case LAHKA
    case SREDNJA
    case TEZKA

    var labelSl: String {
        switch self {
        case .LAHKA: return "Lahka"
        case .SREDNJA: return "Srednja"
        case .TEZKA: return "Težka"
        }
    }
}

struct PlayerState: Codable, Hashable, Identifiable {
    let id: String
    var name: String
    var color: PlayerColor
    var seat: SeatPosition
    var isBot: Bool = false
    var botDifficulty: BotDifficulty = .SREDNJA
    var isConnected: Bool = true
    var surovine: [ResourceType: Int] = Dictionary(uniqueKeysWithValues: ResourceType.allCases.map { ($0, 0) })
    var devCards: [DevCardInHand] = []
    var playedKnights: Int = 0
    var roadLength: Int = 0
    var hasLongestRoad: Bool = false
    var hasLargestArmy: Bool = false
    var publicVictoryPoints: Int = 0
    var hiddenVictoryPoints: Int = 0

    var totalResourceCount: Int {
        surovine.values.reduce(0, +)
    }

    var totalVictoryPoints: Int {
        publicVictoryPoints + hiddenVictoryPoints
    }
}

enum GamePhase: String, Codable, Hashable {
    case LOBBY
    case ZACETNA_POSTAVITEV_NASELJA
    case ZACETNA_POSTAVITEV_CESTE
    case MET_KOCK
    case CAKANJE_NA_ODLAGANJE
    case PREMIK_ROPARJA
    case GLAVNA_FAZA
    case GRADNJA_CEST_KARTA
    case KONEC_IGRE
}

enum BuildIntent: String, Codable, Hashable {
    case NONE
    case ROAD
    case SETTLEMENT
    case CITY
    case ROBBER_MOVE
}

struct TradeOffer: Codable, Hashable, Identifiable {
    let id: String
    let fromPlayerId: String
    let toPlayerId: String?
    let offer: [ResourceType: Int]
    let request: [ResourceType: Int]
    var declinedByPlayerIds: Set<String> = []
}

struct DiceRoll: Codable, Hashable {
    let die1: Int
    let die2: Int

    var sum: Int { die1 + die2 }
}

struct GameState: Codable, Hashable {
    var gameId: String = "default"
    var phase: GamePhase = .LOBBY
    var turnNumber: Int = 0
    var players: [PlayerState] = []
    var activePlayerIndex: Int = 0
    var tiles: [Tile] = []
    var ports: [Port] = []
    var roads: [Road] = []
    var buildings: [Building] = []
    var robber: Robber = Robber(tileId: 0)
    var devCardDeck: [DevCardType] = []
    var lastDiceRoll: DiceRoll? = nil
    var playedDevCardThisTurn: Bool = false
    var pendingDiscardPlayerIds: Set<String> = []
    var pendingRoadBuildingRemaining: Int = 0
    var setupOrderIndices: [Int] = []
    var setupStepIndex: Int = 0
    var lastSetupSettlementVertexId: Int? = nil
    var activeTrades: [TradeOffer] = []
    var buildIntentByPlayer: [String: BuildIntent] = [:]
    var winnerPlayerId: String? = nil
    var log: [String] = []

    var activePlayer: PlayerState? {
        guard players.indices.contains(activePlayerIndex) else { return nil }
        return players[activePlayerIndex]
    }

    func player(byId id: String) -> PlayerState? {
        players.first { $0.id == id }
    }
}
