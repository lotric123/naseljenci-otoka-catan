package si.otoknaseljencev.shared.model

import kotlinx.serialization.Serializable

@Serializable
enum class GamePhase(val labelSl: String) {
    LOBBY("Čakalnica"),
    ZACETNA_POSTAVITEV_NASELJA("Začetna postavitev: postavi naselje"),
    ZACETNA_POSTAVITEV_CESTE("Začetna postavitev: postavi cesto"),
    MET_KOCK("Met kock"),
    CAKANJE_NA_ODLAGANJE("Odlaganje kart (vržena 7)"),
    PREMIK_ROPARJA("Premakni roparja"),
    GLAVNA_FAZA("Glavna faza poteze"),
    GRADNJA_CEST_KARTA("Gradnja cest (razvojna karta)"),
    KONEC_IGRE("Konec igre")
}

@Serializable
enum class BuildIntent {
    NONE,
    ROAD,
    SETTLEMENT,
    CITY,
    ROBBER
}

@Serializable
data class TradeOffer(
    val id: String,
    val fromPlayerId: String,
    val offer: Map<ResourceType, Int>,
    val request: Map<ResourceType, Int>,
    val declinedByPlayerIds: Set<String> = emptySet()
)

@Serializable
data class DiceRoll(
    val die1: Int,
    val die2: Int,
    val rollSequence: Long
) {
    val sum: Int get() = die1 + die2
}

@Serializable
data class GameState(
    val phase: GamePhase = GamePhase.LOBBY,
    val tiles: List<Tile> = emptyList(),
    val ports: List<Port> = emptyList(),
    val roads: List<Road> = emptyList(),
    val buildings: List<Building> = emptyList(),
    val robber: Robber = Robber(HexCoord(0, 0)),
    val players: Map<String, PlayerState> = emptyMap(),
    val turnOrder: List<String> = emptyList(),
    val activePlayerIndex: Int = 0,
    val turnNumber: Int = 0,
    val setupRound: Int = 1,
    val lastPlacedSetupVertexId: Int? = null,
    val pendingDiscardPlayerIds: Set<String> = emptySet(),
    val phaseBeforeRobber: GamePhase = GamePhase.GLAVNA_FAZA,
    val freeRoadsRemaining: Int = 0,
    val devCardDeck: List<DevCardType> = emptyList(),
    val playedDevCardThisTurn: Boolean = false,
    val lastDiceRoll: DiceRoll? = null,
    val activeTradeOffer: TradeOffer? = null,
    val winnerId: String? = null,
    val longestRoadLength: Int = 0,
    val largestArmySize: Int = 0,
    val activeBuildIntent: BuildIntent = BuildIntent.NONE,
    val actionLog: List<String> = emptyList()
) {
    val activePlayerId: String?
        get() = turnOrder.getOrNull(activePlayerIndex)

    val activePlayer: PlayerState?
        get() = activePlayerId?.let { players[it] }

    fun buildingAt(vertexId: Int): Building? = buildings.firstOrNull { it.vertexId == vertexId }

    fun roadAt(edgeId: Int): Road? = roads.firstOrNull { it.edgeId == edgeId }

    fun tileAt(coord: HexCoord): Tile? = tiles.firstOrNull { it.coord == coord }
}
