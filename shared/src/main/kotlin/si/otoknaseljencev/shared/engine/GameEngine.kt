package si.otoknaseljencev.shared.engine

import si.otoknaseljencev.shared.model.BoardTopology
import si.otoknaseljencev.shared.model.BotDifficulty
import si.otoknaseljencev.shared.model.BuildIntent
import si.otoknaseljencev.shared.model.Building
import si.otoknaseljencev.shared.model.BuildingType
import si.otoknaseljencev.shared.model.DevCardInHand
import si.otoknaseljencev.shared.model.DevCardType
import si.otoknaseljencev.shared.model.DiceRoll
import si.otoknaseljencev.shared.model.GamePhase
import si.otoknaseljencev.shared.model.GameState
import si.otoknaseljencev.shared.model.HexCoord
import si.otoknaseljencev.shared.model.PlayerColor
import si.otoknaseljencev.shared.model.PlayerState
import si.otoknaseljencev.shared.model.ResourceType
import si.otoknaseljencev.shared.model.Road
import si.otoknaseljencev.shared.model.Robber
import si.otoknaseljencev.shared.model.SeatPosition
import si.otoknaseljencev.shared.model.TileType
import si.otoknaseljencev.shared.model.TradeOffer
import si.otoknaseljencev.shared.protocol.ClientCommand
import si.otoknaseljencev.shared.protocol.DevCardParams
import java.util.UUID
import kotlin.random.Random

sealed class EngineResult {
    data class Success(val state: GameState) : EngineResult()
    data class Failure(val reasonSl: String) : EngineResult()
}

object GameEngine {

    private const val WINNING_VP = 10

    fun createLobbyState(): GameState = GameState(
        phase = GamePhase.LOBBY,
        actionLog = listOf("Igralnica pripravljena. Povežite telefone in začnite igro.")
    )

    fun addOrUpdatePlayer(
        state: GameState,
        playerName: String,
        preferredColor: PlayerColor,
        existingPlayerId: String? = null
    ): Pair<GameState, String>? {
        val trimmedName = playerName.trim().ifEmpty { "Igralec" }

        // Reconnect by explicit playerId or matching name
        val reconnectTarget = existingPlayerId?.let { state.players[it] }
            ?: state.players.values.firstOrNull { it.ime.equals(trimmedName, ignoreCase = true) }

        if (reconnectTarget != null) {
            val updated = reconnectTarget.copy(povezan = true)
            return state.copy(
                players = state.players + (updated.id to updated),
                actionLog = appendLog(state.actionLog, "${updated.ime} se je znova povezal.")
            ) to updated.id
        }

        if (state.phase != GamePhase.LOBBY) {
            return null
        }
        return createAndInsertPlayer(
            state = state,
            name = trimmedName,
            preferredColor = preferredColor,
            botDifficulty = null,
            logMessage = "$trimmedName se je pridružil igri."
        )
    }

    fun addBotPlayer(
        state: GameState,
        difficulty: BotDifficulty,
        preferredColor: PlayerColor,
        customName: String? = null
    ): Pair<GameState, String>? {
        if (state.phase != GamePhase.LOBBY) return null
        val botNumber = state.players.values.count { it.isBot } + 1
        val botName = customName?.trim()?.takeIf { it.isNotEmpty() }
            ?: "Bot $botNumber (${difficulty.labelSl})"
        return createAndInsertPlayer(
            state = state,
            name = botName,
            preferredColor = preferredColor,
            botDifficulty = difficulty,
            logMessage = "$botName je pripravljen za igro."
        )
    }

    fun removePlayer(state: GameState, playerId: String): GameState {
        if (state.phase != GamePhase.LOBBY) return state
        val removed = state.players[playerId] ?: return state
        return state.copy(
            players = state.players - playerId,
            turnOrder = state.turnOrder.filterNot { it == playerId },
            actionLog = appendLog(state.actionLog, "${removed.ime} je zapustil čakalnico.")
        )
    }

    private fun createAndInsertPlayer(
        state: GameState,
        name: String,
        preferredColor: PlayerColor,
        botDifficulty: BotDifficulty?,
        logMessage: String
    ): Pair<GameState, String>? {
        if (state.players.size >= 4) return null

        val usedColors = state.players.values.map { it.barva }.toSet()
        val chosenColor = if (preferredColor !in usedColors) {
            preferredColor
        } else {
            PlayerColor.entries.firstOrNull { it !in usedColors } ?: preferredColor
        }

        val usedSeats = state.players.values.map { it.smerSedenja }.toSet()
        val defaultSeatOrder = listOf(
            SeatPosition.SPODAJ,
            SeatPosition.ZGORAJ,
            SeatPosition.LEVO,
            SeatPosition.DESNO
        )
        val chosenSeat = defaultSeatOrder.firstOrNull { it !in usedSeats } ?: SeatPosition.SPODAJ

        val newId = "p_${UUID.randomUUID().toString().take(8)}"
        val player = PlayerState(
            id = newId,
            ime = name,
            barva = chosenColor,
            smerSedenja = chosenSeat,
            povezan = true,
            botDifficulty = botDifficulty
        )
        val updatedState = state.copy(
            players = state.players + (newId to player),
            turnOrder = state.turnOrder + newId,
            actionLog = appendLog(state.actionLog, logMessage)
        )
        return updatedState to newId
    }

    fun markPlayerDisconnected(state: GameState, playerId: String): GameState {
        val p = state.players[playerId] ?: return state
        return state.copy(
            players = state.players + (playerId to p.copy(povezan = false))
        )
    }

    fun updatePlayerSeat(state: GameState, playerId: String, seat: SeatPosition): GameState {
        val player = state.players[playerId] ?: return state
        val occupant = state.players.values.firstOrNull { it.id != playerId && it.smerSedenja == seat }
        val updatedPlayers = state.players.toMutableMap()
        if (occupant != null) {
            updatedPlayers[occupant.id] = occupant.copy(smerSedenja = player.smerSedenja)
        }
        updatedPlayers[playerId] = player.copy(smerSedenja = seat)
        return state.copy(players = updatedPlayers)
    }

    fun updatePlayerColor(state: GameState, playerId: String, color: PlayerColor): GameState {
        val player = state.players[playerId] ?: return state
        val occupant = state.players.values.firstOrNull { it.id != playerId && it.barva == color }
        val updatedPlayers = state.players.toMutableMap()
        if (occupant != null) {
            updatedPlayers[occupant.id] = occupant.copy(barva = player.barva)
        }
        updatedPlayers[playerId] = player.copy(barva = color)
        return state.copy(players = updatedPlayers)
    }

    fun startGame(state: GameState, random: Random = Random.Default): EngineResult {
        if (state.phase != GamePhase.LOBBY) {
            return EngineResult.Failure("Igra je že v teku.")
        }
        if (state.players.size < 2) {
            return EngineResult.Failure("Za začetek igre sta potrebna vsaj 2 igralca.")
        }

        val tiles = BoardGenerator.generateTiles(random)
        val ports = BoardGenerator.generatePorts(random)
        val desertCoord = tiles.firstOrNull { it.type == TileType.PUSCAVA }?.coord ?: HexCoord(0, 0)
        val devDeck = BoardGenerator.generateDevCardDeck(random)
        val shuffledOrder = state.turnOrder.shuffled(random)

        val resetPlayers = state.players.mapValues { (_, p) ->
            p.copy(
                surovine = ResourceType.entries.associateWith { 0 },
                razvojneKarte = emptyList(),
                odigraniVitezi = 0,
                javneTockeZmage = 0,
                skriteTockeZmage = 0,
                imaNajdaljsoCesto = false,
                imaNajvecjoVojsko = false
            )
        }

        val next = state.copy(
            phase = GamePhase.ZACETNA_POSTAVITEV_NASELJA,
            tiles = tiles,
            ports = ports,
            roads = emptyList(),
            buildings = emptyList(),
            robber = Robber(desertCoord),
            players = resetPlayers,
            turnOrder = shuffledOrder,
            activePlayerIndex = 0,
            turnNumber = 0,
            setupRound = 1,
            lastPlacedSetupVertexId = null,
            pendingDiscardPlayerIds = emptySet(),
            phaseBeforeRobber = GamePhase.GLAVNA_FAZA,
            freeRoadsRemaining = 0,
            devCardDeck = devDeck,
            playedDevCardThisTurn = false,
            lastDiceRoll = null,
            activeTradeOffer = null,
            winnerId = null,
            longestRoadLength = 0,
            largestArmySize = 0,
            activeBuildIntent = BuildIntent.SETTLEMENT,
            actionLog = listOf(
                "Igra se je začela! Na vrsti za prvo naselje je ${resetPlayers[shuffledOrder.first()]?.ime}."
            )
        )
        return EngineResult.Success(next)
    }

    fun getValidSettlementVertices(state: GameState, playerId: String): Set<Int> {
        val playerBuildings = state.buildings.count { it.playerId == playerId && it.type == BuildingType.NASELJE }
        if (playerBuildings >= BuildCosts.MAX_SETTLEMENTS) return emptySet()

        val occupied = state.buildings.map { it.vertexId }.toSet()
        val isSetup = state.phase == GamePhase.ZACETNA_POSTAVITEV_NASELJA

        return BoardTopology.vertices.values.filter { vertex ->
            if (vertex.id in occupied) return@filter false
            // Distance rule: no adjacent vertex may have any building
            if (vertex.adjacentVertices.any { it in occupied }) return@filter false

            if (isSetup) {
                true
            } else {
                // Must touch at least one of the player's own roads
                vertex.adjacentEdges.any { edgeId ->
                    state.roadAt(edgeId)?.playerId == playerId
                }
            }
        }.map { it.id }.toSet()
    }

    fun getValidRoadEdges(state: GameState, playerId: String): Set<Int> {
        val playerRoads = state.roads.count { it.playerId == playerId }
        if (playerRoads >= BuildCosts.MAX_ROADS) return emptySet()

        val occupiedEdges = state.roads.map { it.edgeId }.toSet()

        if (state.phase == GamePhase.ZACETNA_POSTAVITEV_CESTE) {
            val anchorVertex = state.lastPlacedSetupVertexId ?: return emptySet()
            return BoardTopology.vertices[anchorVertex]?.adjacentEdges
                ?.filter { it !in occupiedEdges }
                ?.toSet()
                ?: emptySet()
        }

        return BoardTopology.edges.values.filter { edge ->
            if (edge.id in occupiedEdges) return@filter false
            touchesPlayerNetwork(state, playerId, edge.v1) ||
                touchesPlayerNetwork(state, playerId, edge.v2)
        }.map { it.id }.toSet()
    }

    private fun touchesPlayerNetwork(state: GameState, playerId: String, vertexId: Int): Boolean {
        val building = state.buildingAt(vertexId)
        if (building != null) {
            return building.playerId == playerId
        }
        val vertex = BoardTopology.vertices[vertexId] ?: return false
        return vertex.adjacentEdges.any { adjEdge ->
            state.roadAt(adjEdge)?.playerId == playerId
        }
    }

    fun getValidCityVertices(state: GameState, playerId: String): Set<Int> {
        val playerCities = state.buildings.count { it.playerId == playerId && it.type == BuildingType.MESTO }
        if (playerCities >= BuildCosts.MAX_CITIES) return emptySet()
        return state.buildings
            .filter { it.playerId == playerId && it.type == BuildingType.NASELJE }
            .map { it.vertexId }
            .toSet()
    }

    fun getValidRobberTiles(state: GameState): Set<HexCoord> =
        state.tiles.map { it.coord }.filter { it != state.robber.tileCoord }.toSet()

    fun getRobberVictims(state: GameState, tileCoord: HexCoord, thiefPlayerId: String): List<String> {
        val vertices = BoardTopology.tileVertices[tileCoord] ?: return emptyList()
        return vertices.mapNotNull { vId -> state.buildingAt(vId)?.playerId }
            .distinct()
            .filter { victimId ->
                victimId != thiefPlayerId && (state.players[victimId]?.totalResources() ?: 0) > 0
            }
    }

    fun getTradeRatios(state: GameState, playerId: String): Map<ResourceType, Int> {
        val playerVertices = state.buildings.filter { it.playerId == playerId }.map { it.vertexId }.toSet()
        val touchedPorts = state.ports.filter { port -> port.vertexIds.any { it in playerVertices } }
        val hasGeneral3to1 = touchedPorts.any { it.type.resource == null }

        return ResourceType.entries.associateWith { res ->
            val hasSpecialized = touchedPorts.any { it.type.resource == res }
            when {
                hasSpecialized -> 2
                hasGeneral3to1 -> 3
                else -> 4
            }
        }
    }

    fun applyCommand(
        state: GameState,
        command: ClientCommand,
        random: Random = Random.Default,
        forcedDice: Pair<Int, Int>? = null
    ): EngineResult {
        if (state.phase == GamePhase.KONEC_IGRE) {
            return EngineResult.Failure("Igra je že zaključena.")
        }
        if (state.phase == GamePhase.LOBBY) {
            return EngineResult.Failure("Igra se še ni začela.")
        }

        return when (command) {
            is ClientCommand.JoinGame -> EngineResult.Failure("Prijava v čakalnico poteka ob povezavi.")
            is ClientCommand.RollDice -> handleRollDice(state, command.playerId, random, forcedDice)
            is ClientCommand.DiscardCards -> handleDiscardCards(state, command.playerId, command.cards)
            is ClientCommand.MoveRobber -> handleMoveRobber(state, command.playerId, command.targetTile, command.victimPlayerId, random)
            is ClientCommand.BuildRoad -> handleBuildRoad(state, command.playerId, command.edgeId)
            is ClientCommand.BuildSettlement -> handleBuildSettlement(state, command.playerId, command.vertexId)
            is ClientCommand.UpgradeToCity -> handleUpgradeToCity(state, command.playerId, command.vertexId)
            is ClientCommand.BuyDevCard -> handleBuyDevCard(state, command.playerId)
            is ClientCommand.PlayDevCard -> handlePlayDevCard(state, command.playerId, command.cardType, command.params)
            is ClientCommand.ProposeTrade -> handleProposeTrade(state, command.fromPlayerId, command.offer, command.request)
            is ClientCommand.RespondTrade -> handleRespondTrade(state, command.tradeId, command.playerId, command.accepted)
            is ClientCommand.CancelTrade -> handleCancelTrade(state, command.playerId)
            is ClientCommand.BankTrade -> handleBankTrade(state, command.playerId, command.giveResource, command.giveCount, command.receiveResource)
            is ClientCommand.SelectBuildIntent -> handleSelectBuildIntent(state, command.playerId, command.intent)
            is ClientCommand.EndTurn -> handleEndTurn(state, command.playerId)
        }
    }

    private fun requireActivePlayer(state: GameState, playerId: String): EngineResult.Failure? {
        if (state.activePlayerId != playerId) {
            return EngineResult.Failure("Trenutno nisi na vrsti.")
        }
        return null
    }

    private fun handleRollDice(
        state: GameState,
        playerId: String,
        random: Random,
        forcedDice: Pair<Int, Int>?
    ): EngineResult {
        requireActivePlayer(state, playerId)?.let { return it }
        if (state.phase != GamePhase.MET_KOCK) {
            return EngineResult.Failure("Kocki lahko vržeš samo na začetku svojega kroga.")
        }

        val (d1, d2) = forcedDice ?: (random.nextInt(1, 7) to random.nextInt(1, 7))
        if (d1 !in 1..6 || d2 !in 1..6) {
            return EngineResult.Failure("Neveljavna vrednost kock.")
        }

        val seq = (state.lastDiceRoll?.rollSequence ?: 0L) + 1L
        val roll = DiceRoll(d1, d2, seq)
        val playerName = state.players[playerId]?.ime ?: playerId

        if (roll.sum == 7) {
            val mustDiscard = state.turnOrder.filter { pId ->
                (state.players[pId]?.totalResources() ?: 0) > 7
            }.toSet()

            val nextPhase = if (mustDiscard.isNotEmpty()) {
                GamePhase.CAKANJE_NA_ODLAGANJE
            } else {
                GamePhase.PREMIK_ROPARJA
            }

            return EngineResult.Success(
                state.copy(
                    phase = nextPhase,
                    phaseBeforeRobber = GamePhase.GLAVNA_FAZA,
                    pendingDiscardPlayerIds = mustDiscard,
                    lastDiceRoll = roll,
                    activeBuildIntent = if (nextPhase == GamePhase.PREMIK_ROPARJA) BuildIntent.ROBBER else BuildIntent.NONE,
                    actionLog = appendLog(
                        state.actionLog,
                        "$playerName je vrgel 7 ($d1 + $d2)! " +
                            if (mustDiscard.isNotEmpty()) "Igralci z več kot 7 kartami morajo odložiti polovico."
                            else "Prestavi roparja."
                    )
                )
            )
        }

        val updatedPlayers = state.players.toMutableMap()
        val matchingTiles = state.tiles.filter {
            it.numberToken == roll.sum && it.coord != state.robber.tileCoord
        }
        for (tile in matchingTiles) {
            val resource = tile.type.resource ?: continue
            val tileVertices = BoardTopology.tileVertices[tile.coord] ?: continue
            for (vId in tileVertices) {
                val building = state.buildingAt(vId) ?: continue
                val owner = updatedPlayers[building.playerId] ?: continue
                val amount = if (building.type == BuildingType.MESTO) 2 else 1
                updatedPlayers[owner.id] = owner.copy(
                    surovine = BuildCosts.addResource(owner.surovine, resource, amount)
                )
            }
        }

        return EngineResult.Success(
            state.copy(
                phase = GamePhase.GLAVNA_FAZA,
                players = updatedPlayers,
                lastDiceRoll = roll,
                activeBuildIntent = BuildIntent.NONE,
                actionLog = appendLog(
                    state.actionLog,
                    "$playerName je vrgel ${roll.sum} ($d1 + $d2)."
                )
            )
        )
    }

    private fun handleDiscardCards(
        state: GameState,
        playerId: String,
        cards: Map<ResourceType, Int>
    ): EngineResult {
        if (state.phase != GamePhase.CAKANJE_NA_ODLAGANJE) {
            return EngineResult.Failure("Odlaganje kart trenutno ni potrebno.")
        }
        if (playerId !in state.pendingDiscardPlayerIds) {
            return EngineResult.Failure("Tebi ni treba odlagati kart.")
        }

        val player = state.players[playerId] ?: return EngineResult.Failure("Neznan igralec.")
        val required = player.totalResources() / 2
        if (cards.values.any { it < 0 }) {
            return EngineResult.Failure("Količina kart ne more biti negativna.")
        }
        if (cards.values.sum() != required) {
            return EngineResult.Failure("Odložiti moraš natanko $required kart.")
        }
        if (!BuildCosts.hasResources(player.surovine, cards)) {
            return EngineResult.Failure("Nimaš dovolj izbranih surovin za odlaganje.")
        }

        val updatedPlayer = player.copy(surovine = BuildCosts.subtractResources(player.surovine, cards))
        val remainingPending = state.pendingDiscardPlayerIds - playerId
        val nextPhase = if (remainingPending.isEmpty()) GamePhase.PREMIK_ROPARJA else GamePhase.CAKANJE_NA_ODLAGANJE

        return EngineResult.Success(
            state.copy(
                phase = nextPhase,
                players = state.players + (playerId to updatedPlayer),
                pendingDiscardPlayerIds = remainingPending,
                activeBuildIntent = if (nextPhase == GamePhase.PREMIK_ROPARJA) BuildIntent.ROBBER else BuildIntent.NONE,
                actionLog = appendLog(
                    state.actionLog,
                    "${player.ime} je odložil $required kart."
                )
            )
        )
    }

    private fun handleMoveRobber(
        state: GameState,
        playerId: String,
        targetTile: HexCoord,
        victimPlayerId: String?,
        random: Random
    ): EngineResult {
        requireActivePlayer(state, playerId)?.let { return it }
        if (state.phase != GamePhase.PREMIK_ROPARJA) {
            return EngineResult.Failure("Roparja lahko premakneš samo v fazi premika roparja.")
        }
        if (state.tileAt(targetTile) == null) {
            return EngineResult.Failure("Izbrano polje ne obstaja.")
        }
        if (targetTile == state.robber.tileCoord) {
            return EngineResult.Failure("Roparja moraš prestaviti na drugo polje.")
        }

        val possibleVictims = getRobberVictims(state, targetTile, playerId)
        val chosenVictimId: String? = when {
            possibleVictims.isEmpty() -> null
            victimPlayerId != null -> {
                if (victimPlayerId !in possibleVictims) {
                    return EngineResult.Failure("Izbranemu igralcu na tem polju ni mogoče ukrasti karte.")
                }
                victimPlayerId
            }
            possibleVictims.size == 1 -> possibleVictims.first()
            else -> return EngineResult.Failure("Izberi igralca, ki mu želiš ukrasti karto.")
        }

        val updatedPlayers = state.players.toMutableMap()
        val thief = updatedPlayers.getValue(playerId)
        var stealLog = ""

        if (chosenVictimId != null) {
            val victim = updatedPlayers.getValue(chosenVictimId)
            val pool = buildList {
                for ((res, count) in victim.surovine) {
                    repeat(count) { add(res) }
                }
            }
            if (pool.isNotEmpty()) {
                val stolen = pool[random.nextInt(pool.size)]
                updatedPlayers[chosenVictimId] = victim.copy(
                    surovine = BuildCosts.subtractResources(victim.surovine, mapOf(stolen to 1))
                )
                updatedPlayers[playerId] = thief.copy(
                    surovine = BuildCosts.addResource(thief.surovine, stolen, 1)
                )
                stealLog = " in ukradel 1 karto igralcu ${victim.ime}"
            }
        }

        val resumePhase = if (state.phaseBeforeRobber == GamePhase.MET_KOCK) {
            GamePhase.MET_KOCK
        } else {
            GamePhase.GLAVNA_FAZA
        }

        return EngineResult.Success(
            state.copy(
                phase = resumePhase,
                robber = Robber(targetTile),
                players = updatedPlayers,
                activeBuildIntent = BuildIntent.NONE,
                actionLog = appendLog(
                    state.actionLog,
                    "${thief.ime} je prestavil roparja$stealLog."
                )
            )
        )
    }

    private fun handleBuildSettlement(
        state: GameState,
        playerId: String,
        vertexId: Int
    ): EngineResult {
        requireActivePlayer(state, playerId)?.let { return it }
        if (state.phase != GamePhase.ZACETNA_POSTAVITEV_NASELJA && state.phase != GamePhase.GLAVNA_FAZA) {
            return EngineResult.Failure("Naselja zdaj ni mogoče zgraditi.")
        }
        val player = state.players[playerId] ?: return EngineResult.Failure("Neznan igralec.")
        val validVertices = getValidSettlementVertices(state, playerId)
        if (vertexId !in validVertices) {
            val count = state.buildings.count { it.playerId == playerId && it.type == BuildingType.NASELJE }
            return if (count >= BuildCosts.MAX_SETTLEMENTS) {
                EngineResult.Failure("Dosegel si največje število naselij (${BuildCosts.MAX_SETTLEMENTS}).")
            } else {
                EngineResult.Failure("Neveljavno križišče za naselje (pravilo razmika ali manjkajoča cesta).")
            }
        }

        val isSetup = state.phase == GamePhase.ZACETNA_POSTAVITEV_NASELJA
        if (!isSetup && !BuildCosts.hasResources(player.surovine, BuildCosts.SETTLEMENT)) {
            return EngineResult.Failure("Nimaš dovolj surovin za naselje (potrebuješ les, glino, volno, žito).")
        }

        var nextHand = if (isSetup) {
            player.surovine
        } else {
            BuildCosts.subtractResources(player.surovine, BuildCosts.SETTLEMENT)
        }

        // Second setup settlement grants 1 resource from each adjacent resource-producing tile
        var startingBonusLog = ""
        if (isSetup && state.setupRound == 2) {
            val granted = mutableListOf<String>()
            val adjTiles = BoardTopology.vertices[vertexId]?.adjacentTiles.orEmpty()
            for (coord in adjTiles) {
                val res = state.tileAt(coord)?.type?.resource ?: continue
                nextHand = BuildCosts.addResource(nextHand, res, 1)
                granted.add(res.labelSl)
            }
            if (granted.isNotEmpty()) {
                startingBonusLog = " (začetne surovine: ${granted.joinToString(", ")})"
            }
        }

        val updatedBuildings = state.buildings + Building(vertexId, playerId, BuildingType.NASELJE)
        val updatedPlayers = state.players + (playerId to player.copy(surovine = nextHand))

        var nextState = state.copy(
            buildings = updatedBuildings,
            players = updatedPlayers,
            phase = if (isSetup) GamePhase.ZACETNA_POSTAVITEV_CESTE else state.phase,
            lastPlacedSetupVertexId = if (isSetup) vertexId else state.lastPlacedSetupVertexId,
            activeBuildIntent = if (isSetup) BuildIntent.ROAD else BuildIntent.NONE,
            actionLog = appendLog(
                state.actionLog,
                "${player.ime} je postavil naselje$startingBonusLog."
            )
        )

        nextState = recomputeAwardsAndVictory(nextState)
        return EngineResult.Success(nextState)
    }

    private fun handleBuildRoad(
        state: GameState,
        playerId: String,
        edgeId: Int
    ): EngineResult {
        requireActivePlayer(state, playerId)?.let { return it }
        val isSetup = state.phase == GamePhase.ZACETNA_POSTAVITEV_CESTE
        val isRoadCard = state.phase == GamePhase.GRADNJA_CEST_KARTA
        if (!isSetup && !isRoadCard && state.phase != GamePhase.GLAVNA_FAZA) {
            return EngineResult.Failure("Ceste zdaj ni mogoče zgraditi.")
        }

        val player = state.players[playerId] ?: return EngineResult.Failure("Neznan igralec.")
        val validEdges = getValidRoadEdges(state, playerId)
        if (edgeId !in validEdges) {
            val count = state.roads.count { it.playerId == playerId }
            return if (count >= BuildCosts.MAX_ROADS) {
                EngineResult.Failure("Dosegel si največje število cest (${BuildCosts.MAX_ROADS}).")
            } else {
                EngineResult.Failure("Cesto lahko postaviš samo na prost rob ob svoji mreži.")
            }
        }

        val freeBuild = isSetup || isRoadCard
        if (!freeBuild && !BuildCosts.hasResources(player.surovine, BuildCosts.ROAD)) {
            return EngineResult.Failure("Nimaš dovolj surovin za cesto (potrebuješ les in glino).")
        }

        val nextHand = if (freeBuild) player.surovine else BuildCosts.subtractResources(player.surovine, BuildCosts.ROAD)
        val updatedRoads = state.roads + Road(edgeId, playerId)
        val updatedPlayers = state.players + (playerId to player.copy(surovine = nextHand))

        var nextState = state.copy(
            roads = updatedRoads,
            players = updatedPlayers,
            actionLog = appendLog(state.actionLog, "${player.ime} je zgradil cesto.")
        )
        nextState = recomputeAwardsAndVictory(nextState)
        if (nextState.phase == GamePhase.KONEC_IGRE) {
            return EngineResult.Success(nextState)
        }

        if (isSetup) {
            nextState = advanceSetupAfterRoad(nextState)
        } else if (isRoadCard) {
            val remaining = state.freeRoadsRemaining - 1
            val canPlaceAnother = remaining > 0 && getValidRoadEdges(nextState, playerId).isNotEmpty()
            nextState = if (canPlaceAnother) {
                nextState.copy(
                    freeRoadsRemaining = remaining,
                    activeBuildIntent = BuildIntent.ROAD
                )
            } else {
                val resumePhase = if (state.phaseBeforeRobber == GamePhase.MET_KOCK) {
                    GamePhase.MET_KOCK
                } else {
                    GamePhase.GLAVNA_FAZA
                }
                nextState.copy(
                    phase = resumePhase,
                    freeRoadsRemaining = 0,
                    activeBuildIntent = BuildIntent.NONE
                )
            }
        } else {
            nextState = nextState.copy(activeBuildIntent = BuildIntent.NONE)
        }

        return EngineResult.Success(nextState)
    }

    private fun advanceSetupAfterRoad(state: GameState): GameState {
        val count = state.turnOrder.size
        return if (state.setupRound == 1) {
            if (state.activePlayerIndex < count - 1) {
                val nextIdx = state.activePlayerIndex + 1
                val nextName = state.players[state.turnOrder[nextIdx]]?.ime.orEmpty()
                state.copy(
                    phase = GamePhase.ZACETNA_POSTAVITEV_NASELJA,
                    activePlayerIndex = nextIdx,
                    lastPlacedSetupVertexId = null,
                    activeBuildIntent = BuildIntent.SETTLEMENT,
                    actionLog = appendLog(state.actionLog, "Na vrsti za naselje je $nextName.")
                )
            } else {
                val sameName = state.players[state.turnOrder[state.activePlayerIndex]]?.ime.orEmpty()
                state.copy(
                    phase = GamePhase.ZACETNA_POSTAVITEV_NASELJA,
                    setupRound = 2,
                    lastPlacedSetupVertexId = null,
                    activeBuildIntent = BuildIntent.SETTLEMENT,
                    actionLog = appendLog(state.actionLog, "Drugi krog postavitve! Na vrsti je $sameName.")
                )
            }
        } else {
            if (state.activePlayerIndex > 0) {
                val nextIdx = state.activePlayerIndex - 1
                val nextName = state.players[state.turnOrder[nextIdx]]?.ime.orEmpty()
                state.copy(
                    phase = GamePhase.ZACETNA_POSTAVITEV_NASELJA,
                    activePlayerIndex = nextIdx,
                    lastPlacedSetupVertexId = null,
                    activeBuildIntent = BuildIntent.SETTLEMENT,
                    actionLog = appendLog(state.actionLog, "Na vrsti za 2. naselje je $nextName.")
                )
            } else {
                val firstName = state.players[state.turnOrder.first()]?.ime.orEmpty()
                state.copy(
                    phase = GamePhase.MET_KOCK,
                    activePlayerIndex = 0,
                    turnNumber = 1,
                    lastPlacedSetupVertexId = null,
                    activeBuildIntent = BuildIntent.NONE,
                    actionLog = appendLog(state.actionLog, "Začetna postavitev je končana! Krog 1: $firstName vrže kocki.")
                )
            }
        }
    }

    private fun handleUpgradeToCity(
        state: GameState,
        playerId: String,
        vertexId: Int
    ): EngineResult {
        requireActivePlayer(state, playerId)?.let { return it }
        if (state.phase != GamePhase.GLAVNA_FAZA) {
            return EngineResult.Failure("Mesto lahko nadgradiš samo v glavni fazi poteze.")
        }
        val player = state.players[playerId] ?: return EngineResult.Failure("Neznan igralec.")
        if (vertexId !in getValidCityVertices(state, playerId)) {
            val cities = state.buildings.count { it.playerId == playerId && it.type == BuildingType.MESTO }
            return if (cities >= BuildCosts.MAX_CITIES) {
                EngineResult.Failure("Dosegel si največje število mest (${BuildCosts.MAX_CITIES}).")
            } else {
                EngineResult.Failure("Nadgradiš lahko samo svoje obstoječe naselje.")
            }
        }
        if (!BuildCosts.hasResources(player.surovine, BuildCosts.CITY)) {
            return EngineResult.Failure("Nimaš dovolj surovin za mesto (potrebuješ 2 žita in 3 rude).")
        }

        val updatedBuildings = state.buildings.map { b ->
            if (b.vertexId == vertexId) b.copy(type = BuildingType.MESTO) else b
        }
        val updatedPlayer = player.copy(surovine = BuildCosts.subtractResources(player.surovine, BuildCosts.CITY))
        var nextState = state.copy(
            buildings = updatedBuildings,
            players = state.players + (playerId to updatedPlayer),
            activeBuildIntent = BuildIntent.NONE,
            actionLog = appendLog(state.actionLog, "${player.ime} je nadgradil naselje v mesto.")
        )
        nextState = recomputeAwardsAndVictory(nextState)
        return EngineResult.Success(nextState)
    }

    private fun handleBuyDevCard(state: GameState, playerId: String): EngineResult {
        requireActivePlayer(state, playerId)?.let { return it }
        if (state.phase != GamePhase.GLAVNA_FAZA) {
            return EngineResult.Failure("Razvojno karto lahko kupiš samo v glavni fazi poteze.")
        }
        if (state.devCardDeck.isEmpty()) {
            return EngineResult.Failure("V kupčku ni več razvojnih kart.")
        }
        val player = state.players[playerId] ?: return EngineResult.Failure("Neznan igralec.")
        if (!BuildCosts.hasResources(player.surovine, BuildCosts.DEV_CARD)) {
            return EngineResult.Failure("Nimaš dovolj surovin za razvojno karto (volna, žito, ruda).")
        }

        val drawnType = state.devCardDeck.first()
        val newCard = DevCardInHand(
            id = "dc_${UUID.randomUUID().toString().take(8)}",
            type = drawnType,
            boughtOnTurn = state.turnNumber
        )
        val hiddenDelta = if (drawnType == DevCardType.TOCKA_ZMAGE) 1 else 0
        val updatedPlayer = player.copy(
            surovine = BuildCosts.subtractResources(player.surovine, BuildCosts.DEV_CARD),
            razvojneKarte = player.razvojneKarte + newCard,
            skriteTockeZmage = player.skriteTockeZmage + hiddenDelta
        )

        var nextState = state.copy(
            devCardDeck = state.devCardDeck.drop(1),
            players = state.players + (playerId to updatedPlayer),
            actionLog = appendLog(state.actionLog, "${player.ime} je kupil razvojno karto.")
        )
        nextState = recomputeAwardsAndVictory(nextState)
        return EngineResult.Success(nextState)
    }

    private fun handlePlayDevCard(
        state: GameState,
        playerId: String,
        cardType: DevCardType,
        params: DevCardParams
    ): EngineResult {
        requireActivePlayer(state, playerId)?.let { return it }
        if (state.phase != GamePhase.MET_KOCK && state.phase != GamePhase.GLAVNA_FAZA) {
            return EngineResult.Failure("Razvojne karte zdaj ni mogoče odigrati.")
        }
        if (cardType == DevCardType.TOCKA_ZMAGE) {
            return EngineResult.Failure("Karta z točko zmage se šteje samodejno in je ni treba odigrati.")
        }
        if (state.playedDevCardThisTurn) {
            return EngineResult.Failure("V enem krogu lahko odigraš največ eno razvojno karto.")
        }

        val player = state.players[playerId] ?: return EngineResult.Failure("Neznan igralec.")
        val playableCard = player.razvojneKarte.firstOrNull {
            it.type == cardType && it.boughtOnTurn < state.turnNumber
        } ?: return EngineResult.Failure("Nimaš odigralne karte ${cardType.titleSl} (karte, kupljene v tem krogu, počakajo do naslednjega).")

        val remainingCards = player.razvojneKarte.filterNot { it.id == playableCard.id }

        return when (cardType) {
            DevCardType.VITEZ -> {
                val updatedPlayer = player.copy(
                    razvojneKarte = remainingCards,
                    odigraniVitezi = player.odigraniVitezi + 1
                )
                var nextState = state.copy(
                    phase = GamePhase.PREMIK_ROPARJA,
                    phaseBeforeRobber = state.phase,
                    players = state.players + (playerId to updatedPlayer),
                    playedDevCardThisTurn = true,
                    activeBuildIntent = BuildIntent.ROBBER,
                    actionLog = appendLog(state.actionLog, "${player.ime} je odigral Viteza.")
                )
                nextState = recomputeAwardsAndVictory(nextState)
                EngineResult.Success(nextState)
            }

            DevCardType.GRADNJA_CEST -> {
                val remainingPieces = BuildCosts.MAX_ROADS - state.roads.count { it.playerId == playerId }
                if (remainingPieces <= 0) {
                    return EngineResult.Failure("Nimaš več prostih cest za postavitev.")
                }
                val updatedPlayer = player.copy(razvojneKarte = remainingCards)
                val tempState = state.copy(
                    phase = GamePhase.GRADNJA_CEST_KARTA,
                    phaseBeforeRobber = state.phase,
                    freeRoadsRemaining = minOf(2, remainingPieces),
                    players = state.players + (playerId to updatedPlayer),
                    playedDevCardThisTurn = true,
                    activeBuildIntent = BuildIntent.ROAD,
                    actionLog = appendLog(state.actionLog, "${player.ime} je odigral karto Gradnja cest.")
                )
                if (getValidRoadEdges(tempState, playerId).isEmpty()) {
                    return EngineResult.Failure("Na plošči ni prostega mesta za gradnjo ceste.")
                }
                EngineResult.Success(tempState)
            }

            DevCardType.LETO_OBILJA -> {
                val r1 = params.resource1 ?: return EngineResult.Failure("Izberi prvo surovino za Leto obilja.")
                val r2 = params.resource2 ?: return EngineResult.Failure("Izberi drugo surovino za Leto obilja.")
                var nextHand = BuildCosts.addResource(player.surovine, r1, 1)
                nextHand = BuildCosts.addResource(nextHand, r2, 1)
                val updatedPlayer = player.copy(
                    surovine = nextHand,
                    razvojneKarte = remainingCards
                )
                EngineResult.Success(
                    state.copy(
                        players = state.players + (playerId to updatedPlayer),
                        playedDevCardThisTurn = true,
                        actionLog = appendLog(
                            state.actionLog,
                            "${player.ime} je odigral Leto obilja (${r1.labelSl}, ${r2.labelSl})."
                        )
                    )
                )
            }

            DevCardType.MONOPOL -> {
                val targetRes = params.resource1 ?: return EngineResult.Failure("Izberi surovino za Monopol.")
                var collected = 0
                val updatedPlayers = state.players.toMutableMap()
                for ((otherId, other) in state.players) {
                    if (otherId == playerId) continue
                    val count = other.resourceCount(targetRes)
                    if (count > 0) {
                        collected += count
                        updatedPlayers[otherId] = other.copy(
                            surovine = BuildCosts.subtractResources(other.surovine, mapOf(targetRes to count))
                        )
                    }
                }
                updatedPlayers[playerId] = player.copy(
                    surovine = BuildCosts.addResource(player.surovine, targetRes, collected),
                    razvojneKarte = remainingCards
                )
                EngineResult.Success(
                    state.copy(
                        players = updatedPlayers,
                        playedDevCardThisTurn = true,
                        actionLog = appendLog(
                            state.actionLog,
                            "${player.ime} je razglasil monopol nad ${targetRes.pluralSl} (prejel $collected)."
                        )
                    )
                )
            }

            DevCardType.TOCKA_ZMAGE -> EngineResult.Failure("Neveljavna akcija.")
        }
    }

    private fun handleProposeTrade(
        state: GameState,
        fromPlayerId: String,
        offer: Map<ResourceType, Int>,
        request: Map<ResourceType, Int>
    ): EngineResult {
        requireActivePlayer(state, fromPlayerId)?.let { return it }
        if (state.phase != GamePhase.GLAVNA_FAZA) {
            return EngineResult.Failure("Trgovanje je mogoče samo v glavni fazi poteze.")
        }
        if (state.activeTradeOffer != null) {
            return EngineResult.Failure("Aktivna trgovinska ponudba že čaka na odgovor.")
        }
        if (offer.values.any { it < 0 } || request.values.any { it < 0 }) {
            return EngineResult.Failure("Količine ne morejo biti negativne.")
        }
        val cleanOffer = offer.filterValues { it > 0 }
        val cleanRequest = request.filterValues { it > 0 }
        if (cleanOffer.isEmpty() || cleanRequest.isEmpty()) {
            return EngineResult.Failure("Ponudba in zahteva morata vsebovati vsaj po eno surovino.")
        }

        val player = state.players[fromPlayerId] ?: return EngineResult.Failure("Neznan igralec.")
        if (!BuildCosts.hasResources(player.surovine, cleanOffer)) {
            return EngineResult.Failure("Nimaš dovolj ponujenih surovin.")
        }

        val trade = TradeOffer(
            id = "tr_${UUID.randomUUID().toString().take(8)}",
            fromPlayerId = fromPlayerId,
            offer = cleanOffer,
            request = cleanRequest
        )
        return EngineResult.Success(
            state.copy(
                activeTradeOffer = trade,
                actionLog = appendLog(state.actionLog, "${player.ime} je poslal trgovinsko ponudbo.")
            )
        )
    }

    private fun handleRespondTrade(
        state: GameState,
        tradeId: String,
        playerId: String,
        accepted: Boolean
    ): EngineResult {
        val trade = state.activeTradeOffer ?: return EngineResult.Failure("Ni aktivne trgovinske ponudbe.")
        if (trade.id != tradeId) {
            return EngineResult.Failure("Ta trgovinska ponudba ni več veljavna.")
        }
        if (playerId == trade.fromPlayerId) {
            return EngineResult.Failure("Ne moreš odgovoriti na lastno ponudbo.")
        }
        if (playerId in trade.declinedByPlayerIds) {
            return EngineResult.Failure("Na to ponudbo si že odgovoril.")
        }

        val responder = state.players[playerId] ?: return EngineResult.Failure("Neznan igralec.")
        val proposer = state.players[trade.fromPlayerId] ?: return EngineResult.Failure("Neznan ponudnik.")

        if (!accepted) {
            val newDeclined = trade.declinedByPlayerIds + playerId
            val allOthersDeclined = state.turnOrder
                .filter { it != trade.fromPlayerId }
                .all { it in newDeclined }
            return EngineResult.Success(
                state.copy(
                    activeTradeOffer = if (allOthersDeclined) null else trade.copy(declinedByPlayerIds = newDeclined),
                    actionLog = appendLog(state.actionLog, "${responder.ime} je zavrnil menjavo.")
                )
            )
        }

        if (!BuildCosts.hasResources(responder.surovine, trade.request)) {
            return EngineResult.Failure("Nimaš dovolj zahtevanih surovin za sprejem menjave.")
        }
        if (!BuildCosts.hasResources(proposer.surovine, trade.offer)) {
            return EngineResult.Failure("Ponudnik nima več ponujenih surovin.")
        }

        val updatedProposer = proposer.copy(
            surovine = BuildCosts.addResources(
                BuildCosts.subtractResources(proposer.surovine, trade.offer),
                trade.request
            )
        )
        val updatedResponder = responder.copy(
            surovine = BuildCosts.addResources(
                BuildCosts.subtractResources(responder.surovine, trade.request),
                trade.offer
            )
        )

        return EngineResult.Success(
            state.copy(
                players = state.players + (proposer.id to updatedProposer) + (responder.id to updatedResponder),
                activeTradeOffer = null,
                actionLog = appendLog(
                    state.actionLog,
                    "${proposer.ime} in ${responder.ime} sta opravila menjavo."
                )
            )
        )
    }

    private fun handleCancelTrade(state: GameState, playerId: String): EngineResult {
        val trade = state.activeTradeOffer ?: return EngineResult.Failure("Ni aktivne ponudbe za preklic.")
        if (trade.fromPlayerId != playerId) {
            return EngineResult.Failure("Ponudbo lahko prekliče samo njen pošiljatelj.")
        }
        return EngineResult.Success(state.copy(activeTradeOffer = null))
    }

    private fun handleBankTrade(
        state: GameState,
        playerId: String,
        giveResource: ResourceType,
        giveCount: Int,
        receiveResource: ResourceType
    ): EngineResult {
        requireActivePlayer(state, playerId)?.let { return it }
        if (state.phase != GamePhase.GLAVNA_FAZA) {
            return EngineResult.Failure("Menjava z banko je mogoča samo v glavni fazi poteze.")
        }
        if (giveResource == receiveResource) {
            return EngineResult.Failure("Izberi dve različni surovini.")
        }
        val ratios = getTradeRatios(state, playerId)
        val expectedRatio = ratios.getValue(giveResource)
        if (giveCount != expectedRatio) {
            return EngineResult.Failure("Za ${giveResource.pluralSl} velja menjalno razmerje $expectedRatio:1.")
        }
        val player = state.players[playerId] ?: return EngineResult.Failure("Neznan igralec.")
        if (player.resourceCount(giveResource) < giveCount) {
            return EngineResult.Failure("Nimaš dovolj ${giveResource.pluralSl} za menjavo.")
        }

        val updatedHand = BuildCosts.addResource(
            BuildCosts.subtractResources(player.surovine, mapOf(giveResource to giveCount)),
            receiveResource,
            1
        )
        return EngineResult.Success(
            state.copy(
                players = state.players + (playerId to player.copy(surovine = updatedHand)),
                actionLog = appendLog(
                    state.actionLog,
                    "${player.ime} je zamenjal ${giveCount}x ${giveResource.labelSl} za 1x ${receiveResource.labelSl}."
                )
            )
        )
    }

    private fun handleSelectBuildIntent(
        state: GameState,
        playerId: String,
        intent: BuildIntent
    ): EngineResult {
        requireActivePlayer(state, playerId)?.let { return it }
        if (state.phase != GamePhase.GLAVNA_FAZA && intent != BuildIntent.NONE) {
            return EngineResult.Failure("Gradnjo lahko izbereš samo v glavni fazi poteze.")
        }
        val player = state.players[playerId] ?: return EngineResult.Failure("Neznan igralec.")
        when (intent) {
            BuildIntent.ROAD -> {
                if (!BuildCosts.hasResources(player.surovine, BuildCosts.ROAD)) {
                    return EngineResult.Failure("Nimaš dovolj surovin za cesto.")
                }
                if (getValidRoadEdges(state, playerId).isEmpty()) {
                    val count = state.roads.count { it.playerId == playerId }
                    return if (count >= BuildCosts.MAX_ROADS) {
                        EngineResult.Failure("Dosegel si največje število cest (${BuildCosts.MAX_ROADS}).")
                    } else {
                        EngineResult.Failure("Ni prostega mesta za cesto.")
                    }
                }
            }
            BuildIntent.SETTLEMENT -> {
                if (!BuildCosts.hasResources(player.surovine, BuildCosts.SETTLEMENT)) {
                    return EngineResult.Failure("Nimaš dovolj surovin za naselje.")
                }
                if (getValidSettlementVertices(state, playerId).isEmpty()) {
                    val count = state.buildings.count { it.playerId == playerId && it.type == BuildingType.NASELJE }
                    return if (count >= BuildCosts.MAX_SETTLEMENTS) {
                        EngineResult.Failure(
                            "Dosegel si največje število naselij (${BuildCosts.MAX_SETTLEMENTS}). Za novo naselje najprej nadgradi obstoječe naselje v mesto."
                        )
                    } else {
                        EngineResult.Failure("Ni veljavnega križišča za naselje.")
                    }
                }
            }
            BuildIntent.CITY -> {
                if (!BuildCosts.hasResources(player.surovine, BuildCosts.CITY)) {
                    return EngineResult.Failure("Nimaš dovolj surovin za mesto.")
                }
                if (getValidCityVertices(state, playerId).isEmpty()) {
                    val count = state.buildings.count { it.playerId == playerId && it.type == BuildingType.MESTO }
                    return if (count >= BuildCosts.MAX_CITIES) {
                        EngineResult.Failure("Dosegel si največje število mest (${BuildCosts.MAX_CITIES}).")
                    } else {
                        EngineResult.Failure("Nimaš naselja za nadgradnjo v mesto.")
                    }
                }
            }
            BuildIntent.ROBBER -> {
                if (state.phase != GamePhase.PREMIK_ROPARJA) {
                    return EngineResult.Failure("Roparja zdaj ne moreš premikati.")
                }
            }
            BuildIntent.NONE -> Unit
        }
        return EngineResult.Success(state.copy(activeBuildIntent = intent))
    }

    private fun handleEndTurn(state: GameState, playerId: String): EngineResult {
        requireActivePlayer(state, playerId)?.let { return it }
        if (state.phase != GamePhase.GLAVNA_FAZA) {
            return EngineResult.Failure("Krog lahko končaš samo po metu kock v glavni fazi.")
        }

        val nextIdx = (state.activePlayerIndex + 1) % state.turnOrder.size
        val nextName = state.players[state.turnOrder[nextIdx]]?.ime.orEmpty()

        return EngineResult.Success(
            state.copy(
                phase = GamePhase.MET_KOCK,
                activePlayerIndex = nextIdx,
                turnNumber = state.turnNumber + 1,
                playedDevCardThisTurn = false,
                activeTradeOffer = null,
                activeBuildIntent = BuildIntent.NONE,
                actionLog = appendLog(state.actionLog, "Na vrsti je $nextName.")
            )
        )
    }

    private fun recomputeAwardsAndVictory(state: GameState): GameState {
        // 1. Longest Road (>= 5)
        val roadLengths = state.turnOrder.associateWith { pId ->
            LongestRoadCalculator.calculate(pId, state.roads, state.buildings)
        }
        val currentRoadHolder = state.players.values.firstOrNull { it.imaNajdaljsoCesto }?.id
        val currentHolderLen = currentRoadHolder?.let { roadLengths[it] ?: 0 } ?: 0
        val maxRoadLen = roadLengths.values.maxOrNull() ?: 0

        val newRoadHolder: String? = when {
            maxRoadLen < 5 -> null
            currentRoadHolder != null && currentHolderLen >= 5 -> {
                val beaters = roadLengths.filter { (_, len) -> len > currentHolderLen }
                if (beaters.isEmpty()) currentRoadHolder
                else {
                    val top = beaters.values.max()
                    val topIds = beaters.filterValues { it == top }.keys
                    if (topIds.size == 1) topIds.first() else currentRoadHolder
                }
            }
            else -> {
                val topIds = roadLengths.filterValues { it == maxRoadLen }.keys
                if (topIds.size == 1) topIds.first() else null
            }
        }
        val newLongestRoadLength = newRoadHolder?.let { roadLengths[it] ?: 0 } ?: 0

        // 2. Largest Army (>= 3 knights)
        val currentArmyHolder = state.players.values.firstOrNull { it.imaNajvecjoVojsko }?.id
        val currentArmyLen = currentArmyHolder?.let { state.players[it]?.odigraniVitezi ?: 0 } ?: 0
        var newArmyHolder = currentArmyHolder
        var newArmySize = currentArmyLen
        for (pId in state.turnOrder) {
            val knights = state.players[pId]?.odigraniVitezi ?: 0
            if (knights >= 3) {
                if (newArmyHolder == null || knights > newArmySize) {
                    newArmyHolder = pId
                    newArmySize = knights
                }
            }
        }

        // 3. Recompute public VP for every player
        val updatedPlayers = state.players.mapValues { (pId, p) ->
            val settlementVp = state.buildings.count { it.playerId == pId && it.type == BuildingType.NASELJE }
            val cityVp = state.buildings.count { it.playerId == pId && it.type == BuildingType.MESTO } * 2
            val hasRoad = pId == newRoadHolder
            val hasArmy = pId == newArmyHolder
            val publicVp = settlementVp + cityVp + (if (hasRoad) 2 else 0) + (if (hasArmy) 2 else 0)
            p.copy(
                imaNajdaljsoCesto = hasRoad,
                imaNajvecjoVojsko = hasArmy,
                javneTockeZmage = publicVp
            )
        }

        val activeId = state.activePlayerId
        val activeTotalVp = activeId?.let { updatedPlayers[it]?.totalVictoryPoints() ?: 0 } ?: 0
        val won = activeId != null && activeTotalVp >= WINNING_VP

        return state.copy(
            players = updatedPlayers,
            longestRoadLength = newLongestRoadLength,
            largestArmySize = newArmySize,
            phase = if (won) GamePhase.KONEC_IGRE else state.phase,
            winnerId = if (won) activeId else state.winnerId,
            activeBuildIntent = if (won) BuildIntent.NONE else state.activeBuildIntent,
            actionLog = if (won) {
                val winnerName = updatedPlayers[activeId]?.ime.orEmpty()
                appendLog(state.actionLog, "ZMAGA! $winnerName je dosegel $activeTotalVp točk zmage!")
            } else {
                state.actionLog
            }
        )
    }

    private fun appendLog(log: List<String>, entry: String): List<String> =
        (log + entry).takeLast(25)
}
