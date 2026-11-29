package si.otoknaseljencev.shared.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import si.otoknaseljencev.shared.engine.GameEngine
import si.otoknaseljencev.shared.model.BoardTopology
import si.otoknaseljencev.shared.model.BotDifficulty
import si.otoknaseljencev.shared.model.BuildIntent
import si.otoknaseljencev.shared.model.Building
import si.otoknaseljencev.shared.model.DevCardInHand
import si.otoknaseljencev.shared.model.DevCardType
import si.otoknaseljencev.shared.model.DiceRoll
import si.otoknaseljencev.shared.model.GamePhase
import si.otoknaseljencev.shared.model.GameState
import si.otoknaseljencev.shared.model.HexCoord
import si.otoknaseljencev.shared.model.PlayerColor
import si.otoknaseljencev.shared.model.Port
import si.otoknaseljencev.shared.model.ResourceType
import si.otoknaseljencev.shared.model.Road
import si.otoknaseljencev.shared.model.Robber
import si.otoknaseljencev.shared.model.SeatPosition
import si.otoknaseljencev.shared.model.Tile
import si.otoknaseljencev.shared.model.TradeOffer

val ProtocolJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    classDiscriminator = "type"
}

@Serializable
data class DevCardParams(
    val resource1: ResourceType? = null,
    val resource2: ResourceType? = null
)

@Serializable
sealed interface ClientCommand {
    @Serializable
    @SerialName("JoinGame")
    data class JoinGame(
        val playerName: String,
        val preferredColor: PlayerColor = PlayerColor.RDECA,
        val playerId: String? = null
    ) : ClientCommand

    @Serializable
    @SerialName("RollDice")
    data class RollDice(val playerId: String) : ClientCommand

    @Serializable
    @SerialName("DiscardCards")
    data class DiscardCards(
        val playerId: String,
        val cards: Map<ResourceType, Int>
    ) : ClientCommand

    @Serializable
    @SerialName("MoveRobber")
    data class MoveRobber(
        val playerId: String,
        val targetTile: HexCoord,
        val victimPlayerId: String? = null
    ) : ClientCommand

    @Serializable
    @SerialName("BuildRoad")
    data class BuildRoad(val playerId: String, val edgeId: Int) : ClientCommand

    @Serializable
    @SerialName("BuildSettlement")
    data class BuildSettlement(val playerId: String, val vertexId: Int) : ClientCommand

    @Serializable
    @SerialName("UpgradeToCity")
    data class UpgradeToCity(val playerId: String, val vertexId: Int) : ClientCommand

    @Serializable
    @SerialName("BuyDevCard")
    data class BuyDevCard(val playerId: String) : ClientCommand

    @Serializable
    @SerialName("PlayDevCard")
    data class PlayDevCard(
        val playerId: String,
        val cardType: DevCardType,
        val params: DevCardParams = DevCardParams()
    ) : ClientCommand

    @Serializable
    @SerialName("ProposeTrade")
    data class ProposeTrade(
        val fromPlayerId: String,
        val offer: Map<ResourceType, Int>,
        val request: Map<ResourceType, Int>
    ) : ClientCommand

    @Serializable
    @SerialName("RespondTrade")
    data class RespondTrade(
        val tradeId: String,
        val playerId: String,
        val accepted: Boolean
    ) : ClientCommand

    @Serializable
    @SerialName("CancelTrade")
    data class CancelTrade(val playerId: String) : ClientCommand

    @Serializable
    @SerialName("BankTrade")
    data class BankTrade(
        val playerId: String,
        val giveResource: ResourceType,
        val giveCount: Int,
        val receiveResource: ResourceType
    ) : ClientCommand

    @Serializable
    @SerialName("SelectBuildIntent")
    data class SelectBuildIntent(
        val playerId: String,
        val intent: BuildIntent
    ) : ClientCommand

    @Serializable
    @SerialName("EndTurn")
    data class EndTurn(val playerId: String) : ClientCommand
}

@Serializable
data class PublicPlayerInfo(
    val id: String,
    val ime: String,
    val barva: PlayerColor,
    val smerSedenja: SeatPosition,
    val steviloSurovin: Int,
    val steviloRazvojnihKart: Int,
    val odigraniVitezi: Int,
    val javneTockeZmage: Int,
    val imaNajdaljsoCesto: Boolean,
    val imaNajvecjoVojsko: Boolean,
    val povezan: Boolean,
    val botDifficulty: BotDifficulty? = null
)

@Serializable
data class ValidBuildTargets(
    val vertices: Set<Int> = emptySet(),
    val edges: Set<Int> = emptySet(),
    val tiles: Set<HexCoord> = emptySet()
)

@Serializable
sealed interface ServerMessage {

    @Serializable
    @SerialName("JoinAccepted")
    data class JoinAccepted(
        val playerId: String,
        val playerName: String,
        val color: PlayerColor
    ) : ServerMessage

    @Serializable
    @SerialName("PublicBoardUpdate")
    data class PublicBoardUpdate(
        val phase: GamePhase,
        val tiles: List<Tile>,
        val ports: List<Port>,
        val roads: List<Road>,
        val buildings: List<Building>,
        val robber: Robber,
        val players: List<PublicPlayerInfo>,
        val turnOrder: List<String>,
        val activePlayerId: String?,
        val turnNumber: Int,
        val setupRound: Int,
        val lastDiceRoll: DiceRoll?,
        val activeTradeOffer: TradeOffer?,
        val pendingDiscardCounts: Map<String, Int>,
        val devCardsRemaining: Int,
        val playedDevCardThisTurn: Boolean,
        val activeBuildIntent: BuildIntent,
        val validTargets: ValidBuildTargets,
        val winnerId: String?,
        val actionLog: List<String>
    ) : ServerMessage

    @Serializable
    @SerialName("PrivateHandUpdate")
    data class PrivateHandUpdate(
        val playerId: String,
        val surovine: Map<ResourceType, Int>,
        val razvojneKarte: List<DevCardInHand>,
        val skriteTockeZmage: Int,
        val skupneTockeZmage: Int,
        val tradeRatios: Map<ResourceType, Int>,
        val mustDiscardCount: Int
    ) : ServerMessage

    @Serializable
    @SerialName("ActionError")
    data class ActionError(val message: String) : ServerMessage
}

object StateProjector {

    fun computeValidTargets(state: GameState): ValidBuildTargets {
        val activeId = state.activePlayerId ?: return ValidBuildTargets()
        return when (state.phase) {
            GamePhase.ZACETNA_POSTAVITEV_NASELJA -> ValidBuildTargets(
                vertices = GameEngine.getValidSettlementVertices(state, activeId)
            )
            GamePhase.ZACETNA_POSTAVITEV_CESTE,
            GamePhase.GRADNJA_CEST_KARTA -> ValidBuildTargets(
                edges = GameEngine.getValidRoadEdges(state, activeId)
            )
            GamePhase.PREMIK_ROPARJA -> ValidBuildTargets(
                tiles = GameEngine.getValidRobberTiles(state)
            )
            GamePhase.GLAVNA_FAZA -> when (state.activeBuildIntent) {
                BuildIntent.ROAD -> ValidBuildTargets(
                    edges = GameEngine.getValidRoadEdges(state, activeId)
                )
                BuildIntent.SETTLEMENT -> ValidBuildTargets(
                    vertices = GameEngine.getValidSettlementVertices(state, activeId)
                )
                BuildIntent.CITY -> ValidBuildTargets(
                    vertices = GameEngine.getValidCityVertices(state, activeId)
                )
                BuildIntent.ROBBER, BuildIntent.NONE -> ValidBuildTargets()
            }
            else -> ValidBuildTargets()
        }
    }

    fun toPublicUpdate(state: GameState): ServerMessage.PublicBoardUpdate {
        val orderedIds = if (state.turnOrder.isNotEmpty()) state.turnOrder else state.players.keys.toList()
        val publicPlayers = orderedIds.mapNotNull { id ->
            state.players[id]?.let { p ->
                PublicPlayerInfo(
                    id = p.id,
                    ime = p.ime,
                    barva = p.barva,
                    smerSedenja = p.smerSedenja,
                    steviloSurovin = p.totalResources(),
                    steviloRazvojnihKart = p.razvojneKarte.size,
                    odigraniVitezi = p.odigraniVitezi,
                    javneTockeZmage = p.javneTockeZmage,
                    imaNajdaljsoCesto = p.imaNajdaljsoCesto,
                    imaNajvecjoVojsko = p.imaNajvecjoVojsko,
                    povezan = p.povezan,
                    botDifficulty = p.botDifficulty
                )
            }
        }
        val discardCounts = state.pendingDiscardPlayerIds.associateWith { id ->
            (state.players[id]?.totalResources() ?: 0) / 2
        }
        return ServerMessage.PublicBoardUpdate(
            phase = state.phase,
            tiles = state.tiles,
            ports = state.ports,
            roads = state.roads,
            buildings = state.buildings,
            robber = state.robber,
            players = publicPlayers,
            turnOrder = state.turnOrder,
            activePlayerId = state.activePlayerId,
            turnNumber = state.turnNumber,
            setupRound = state.setupRound,
            lastDiceRoll = state.lastDiceRoll,
            activeTradeOffer = state.activeTradeOffer,
            pendingDiscardCounts = discardCounts,
            devCardsRemaining = state.devCardDeck.size,
            playedDevCardThisTurn = state.playedDevCardThisTurn,
            activeBuildIntent = state.activeBuildIntent,
            validTargets = computeValidTargets(state),
            winnerId = state.winnerId,
            actionLog = state.actionLog
        )
    }

    fun toPrivateHand(state: GameState, playerId: String): ServerMessage.PrivateHandUpdate? {
        val player = state.players[playerId] ?: return null
        val mustDiscard = if (
            state.phase == GamePhase.CAKANJE_NA_ODLAGANJE &&
            playerId in state.pendingDiscardPlayerIds
        ) {
            player.totalResources() / 2
        } else {
            0
        }
        return ServerMessage.PrivateHandUpdate(
            playerId = player.id,
            surovine = player.surovine,
            razvojneKarte = player.razvojneKarte,
            skriteTockeZmage = player.skriteTockeZmage,
            skupneTockeZmage = player.totalVictoryPoints(),
            tradeRatios = GameEngine.getTradeRatios(state, playerId),
            mustDiscardCount = mustDiscard
        )
    }
}
