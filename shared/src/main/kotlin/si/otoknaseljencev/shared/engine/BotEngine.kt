package si.otoknaseljencev.shared.engine

import si.otoknaseljencev.shared.model.BoardTopology
import si.otoknaseljencev.shared.model.BotDifficulty
import si.otoknaseljencev.shared.model.BuildingType
import si.otoknaseljencev.shared.model.DevCardType
import si.otoknaseljencev.shared.model.GamePhase
import si.otoknaseljencev.shared.model.GameState
import si.otoknaseljencev.shared.model.HexCoord
import si.otoknaseljencev.shared.model.PlayerState
import si.otoknaseljencev.shared.model.ResourceType
import si.otoknaseljencev.shared.model.Road
import si.otoknaseljencev.shared.protocol.ClientCommand
import si.otoknaseljencev.shared.protocol.DevCardParams
import kotlin.math.abs
import kotlin.random.Random

/**
 * Stateless AI decision engine for bot players at three difficulty levels.
 * Computes at most one valid [ClientCommand] per invocation for the given [botId].
 */
object BotEngine {

    fun decideNextCommand(
        state: GameState,
        botId: String,
        random: Random = Random.Default
    ): ClientCommand? {
        val bot = state.players[botId] ?: return null
        val difficulty = bot.botDifficulty ?: return null
        if (state.phase == GamePhase.LOBBY || state.phase == GamePhase.KONEC_IGRE) return null

        // 1. Mandatory discard when 7 was rolled
        if (state.phase == GamePhase.CAKANJE_NA_ODLAGANJE) {
            if (botId in state.pendingDiscardPlayerIds) {
                return ClientCommand.DiscardCards(
                    playerId = botId,
                    cards = chooseDiscardCards(bot, difficulty, random)
                )
            }
            return null
        }

        // 2. Pending trade offer from another player
        val trade = state.activeTradeOffer
        if (trade != null && trade.fromPlayerId != botId && botId !in trade.declinedByPlayerIds) {
            val accepted = evaluateIncomingTrade(state, bot, difficulty, random)
            return ClientCommand.RespondTrade(trade.id, botId, accepted)
        }

        // 3. Only act further when it's this bot's turn
        if (state.activePlayerId != botId) return null

        return when (state.phase) {
            GamePhase.ZACETNA_POSTAVITEV_NASELJA -> chooseSetupSettlement(state, bot, difficulty, random)
            GamePhase.ZACETNA_POSTAVITEV_CESTE -> chooseSetupRoad(state, bot, difficulty, random)
            GamePhase.MET_KOCK -> chooseRollOrPreKnight(state, bot, difficulty)
            GamePhase.PREMIK_ROPARJA -> chooseRobberMove(state, botId, difficulty, random)
            GamePhase.GRADNJA_CEST_KARTA -> chooseRoadBuildingEdge(state, botId, difficulty, random)
            GamePhase.GLAVNA_FAZA -> decideMainPhase(state, bot, difficulty, random)
            GamePhase.LOBBY,
            GamePhase.CAKANJE_NA_ODLAGANJE,
            GamePhase.KONEC_IGRE -> null
        }
    }

    private fun chooseSetupSettlement(
        state: GameState,
        bot: PlayerState,
        difficulty: BotDifficulty,
        random: Random
    ): ClientCommand? {
        val valid = GameEngine.getValidSettlementVertices(state, bot.id)
        if (valid.isEmpty()) return null
        val chosen = when (difficulty) {
            BotDifficulty.LAHKA -> {
                val top = valid.sortedByDescending { scoreVertex(state, bot.id, it, difficulty) + random.nextDouble(-6.0, 6.0) }
                top.first()
            }
            BotDifficulty.SREDNJA,
            BotDifficulty.TEZKA -> valid.maxBy { scoreVertex(state, bot.id, it, difficulty) }
        }
        return ClientCommand.BuildSettlement(bot.id, chosen)
    }

    private fun chooseSetupRoad(
        state: GameState,
        bot: PlayerState,
        difficulty: BotDifficulty,
        random: Random
    ): ClientCommand? {
        val valid = GameEngine.getValidRoadEdges(state, bot.id)
        if (valid.isEmpty()) return null
        if (difficulty == BotDifficulty.LAHKA) {
            return ClientCommand.BuildRoad(bot.id, valid.random(random))
        }
        val anchor = state.lastPlacedSetupVertexId
        val chosen = valid.maxBy { edgeId ->
            val edge = BoardTopology.edges.getValue(edgeId)
            val farV = if (anchor != null) edge.otherVertex(anchor) else edge.v1
            // Look 1 step further for strong expansion vertices
            val expansionScore = BoardTopology.vertices.getValue(farV).adjacentVertices
                .filter { it != anchor }
                .maxOfOrNull { cand ->
                    val occ = state.buildingAt(cand) != null ||
                        BoardTopology.vertices.getValue(cand).adjacentVertices.any { state.buildingAt(it) != null }
                    if (occ) -5.0 else scoreVertex(state, bot.id, cand, difficulty)
                } ?: 0.0
            expansionScore + BoardTopology.vertices.getValue(farV).adjacentTiles.sumOf { tilePips(state, it) } * 0.2
        }
        return ClientCommand.BuildRoad(bot.id, chosen)
    }

    private fun chooseRollOrPreKnight(
        state: GameState,
        bot: PlayerState,
        difficulty: BotDifficulty
    ): ClientCommand {
        if (difficulty != BotDifficulty.LAHKA && !state.playedDevCardThisTurn) {
            val hasKnight = bot.razvojneKarte.any {
                it.type == DevCardType.VITEZ && it.boughtOnTurn < state.turnNumber
            }
            val robberCoord = state.robber.tileCoord
            val robberBlocksBot = BoardTopology.tileVertices[robberCoord].orEmpty()
                .any { state.buildingAt(it)?.playerId == bot.id }
            val robberPips = tilePips(state, robberCoord)
            if (hasKnight && robberBlocksBot && (robberPips >= 3 || difficulty == BotDifficulty.TEZKA)) {
                return ClientCommand.PlayDevCard(bot.id, DevCardType.VITEZ)
            }
        }
        return ClientCommand.RollDice(bot.id)
    }

    private fun chooseRobberMove(
        state: GameState,
        botId: String,
        difficulty: BotDifficulty,
        random: Random
    ): ClientCommand {
        val validTiles = GameEngine.getValidRobberTiles(state).toList()
        if (difficulty == BotDifficulty.LAHKA) {
            val nonOwn = validTiles.filter { coord ->
                BoardTopology.tileVertices[coord].orEmpty().none { state.buildingAt(it)?.playerId == botId }
            }
            val target = (nonOwn.ifEmpty { validTiles }).random(random)
            val victim = GameEngine.getRobberVictims(state, target, botId).firstOrNull()
            return ClientCommand.MoveRobber(botId, target, victim)
        }

        val leaderVp = state.players.values.filter { it.id != botId }.maxOfOrNull { it.javneTockeZmage } ?: 0
        val bestTile = validTiles.maxBy { coord ->
            val verts = BoardTopology.tileVertices[coord].orEmpty()
            var botImpact = 0.0
            var oppImpact = 0.0
            val pips = tilePips(state, coord).toDouble()
            for (vId in verts) {
                val b = state.buildingAt(vId) ?: continue
                val mult = if (b.type == BuildingType.MESTO) 2.0 else 1.0
                if (b.playerId == botId) {
                    botImpact += mult * pips
                } else {
                    val opp = state.players[b.playerId]
                    val oppCards = opp?.totalResources() ?: 0
                    val leaderBonus = if (difficulty == BotDifficulty.TEZKA && (opp?.javneTockeZmage ?: 0) >= leaderVp) 1.6 else 1.0
                    val cardFactor = if (oppCards > 0) 1.0 else 0.25
                    oppImpact += mult * pips * leaderBonus * cardFactor
                }
            }
            oppImpact - botImpact * 2.5
        }

        val victims = GameEngine.getRobberVictims(state, bestTile, botId)
        val bestVictim = victims.maxByOrNull { vId ->
            val opp = state.players[vId]
            (opp?.javneTockeZmage ?: 0) * 10 + (opp?.totalResources() ?: 0)
        }
        return ClientCommand.MoveRobber(botId, bestTile, bestVictim)
    }

    private fun chooseRoadBuildingEdge(
        state: GameState,
        botId: String,
        difficulty: BotDifficulty,
        random: Random
    ): ClientCommand? {
        val valid = GameEngine.getValidRoadEdges(state, botId)
        if (valid.isEmpty()) return null
        val edgeId = if (difficulty == BotDifficulty.LAHKA) {
            valid.random(random)
        } else {
            bestRoadEdge(state, botId, valid, difficulty)
        }
        return ClientCommand.BuildRoad(botId, edgeId)
    }

    private fun decideMainPhase(
        state: GameState,
        bot: PlayerState,
        difficulty: BotDifficulty,
        random: Random
    ): ClientCommand {
        val validCities = GameEngine.getValidCityVertices(state, bot.id)
        val validSettlements = GameEngine.getValidSettlementVertices(state, bot.id)
        val validRoads = GameEngine.getValidRoadEdges(state, bot.id)

        // 1. Play useful dev card (1 per turn)
        if (!state.playedDevCardThisTurn) {
            val playable = bot.razvojneKarte.filter {
                it.type != DevCardType.TOCKA_ZMAGE && it.boughtOnTurn < state.turnNumber
            }
            if (playable.isNotEmpty()) {
                val cardCmd = chooseDevCardToPlay(state, bot, playable.map { it.type }, validRoads, difficulty, random)
                if (cardCmd != null) return cardCmd
            }
        }

        // 2. Upgrade settlement to city
        if (BuildCosts.hasResources(bot.surovine, BuildCosts.CITY) && validCities.isNotEmpty()) {
            val vId = if (difficulty == BotDifficulty.LAHKA) {
                validCities.random(random)
            } else {
                validCities.maxBy { vertexPipSum(state, it) }
            }
            return ClientCommand.UpgradeToCity(bot.id, vId)
        }

        // 3. Build settlement
        if (BuildCosts.hasResources(bot.surovine, BuildCosts.SETTLEMENT) && validSettlements.isNotEmpty()) {
            val vId = if (difficulty == BotDifficulty.LAHKA) {
                validSettlements.random(random)
            } else {
                validSettlements.maxBy { scoreVertex(state, bot.id, it, difficulty) }
            }
            return ClientCommand.BuildSettlement(bot.id, vId)
        }

        // 4. Smart bank trade to complete an immediate build or shed >7 cards
        if (difficulty != BotDifficulty.LAHKA || bot.totalResources() >= 8) {
            chooseBankTrade(state, bot, validCities.isNotEmpty(), validSettlements.isNotEmpty(), validRoads.isNotEmpty(), difficulty)?.let {
                return it
            }
        }

        // 5. Build road (when useful or near 7+ cards)
        if (BuildCosts.hasResources(bot.surovine, BuildCosts.ROAD) && validRoads.isNotEmpty()) {
            val shouldBuildRoad = when (difficulty) {
                BotDifficulty.LAHKA -> random.nextFloat() < 0.65f
                BotDifficulty.SREDNJA -> validSettlements.isEmpty() || bot.totalResources() >= 5
                BotDifficulty.TEZKA -> {
                    val myRoadLen = LongestRoadCalculator.calculate(bot.id, state.roads, state.buildings)
                    validSettlements.isEmpty() ||
                        myRoadLen + 1 >= maxOf(5, state.longestRoadLength + 1) ||
                        bot.totalResources() >= 6
                }
            }
            if (shouldBuildRoad) {
                val eId = if (difficulty == BotDifficulty.LAHKA) {
                    validRoads.random(random)
                } else {
                    bestRoadEdge(state, bot.id, validRoads, difficulty)
                }
                return ClientCommand.BuildRoad(bot.id, eId)
            }
        }

        // 6. Buy dev card
        if (BuildCosts.hasResources(bot.surovine, BuildCosts.DEV_CARD) && state.devCardDeck.isNotEmpty()) {
            if (difficulty != BotDifficulty.LAHKA || random.nextFloat() < 0.7f) {
                return ClientCommand.BuyDevCard(bot.id)
            }
        }

        return ClientCommand.EndTurn(bot.id)
    }

    private fun chooseDevCardToPlay(
        state: GameState,
        bot: PlayerState,
        playableTypes: List<DevCardType>,
        validRoads: Set<Int>,
        difficulty: BotDifficulty,
        random: Random
    ): ClientCommand? {
        if (DevCardType.GRADNJA_CEST in playableTypes && validRoads.isNotEmpty()) {
            val remainingRoadPieces = BuildCosts.MAX_ROADS - state.roads.count { it.playerId == bot.id }
            if (remainingRoadPieces > 0) {
                return ClientCommand.PlayDevCard(bot.id, DevCardType.GRADNJA_CEST)
            }
        }

        if (DevCardType.LETO_OBILJA in playableTypes) {
            val (r1, r2) = if (difficulty == BotDifficulty.LAHKA) {
                ResourceType.entries.random(random) to ResourceType.entries.random(random)
            } else {
                pickTwoNeededResources(state, bot)
            }
            return ClientCommand.PlayDevCard(bot.id, DevCardType.LETO_OBILJA, DevCardParams(r1, r2))
        }

        if (DevCardType.MONOPOL in playableTypes) {
            val target = if (difficulty == BotDifficulty.LAHKA) {
                ResourceType.entries.random(random)
            } else {
                pickBestMonopolyResource(state, bot)
            }
            return ClientCommand.PlayDevCard(bot.id, DevCardType.MONOPOL, DevCardParams(resource1 = target))
        }

        if (DevCardType.VITEZ in playableTypes) {
            val robberBlocksBot = BoardTopology.tileVertices[state.robber.tileCoord].orEmpty()
                .any { state.buildingAt(it)?.playerId == bot.id }
            val canClaimArmy = !bot.imaNajvecjoVojsko && bot.odigraniVitezi + 1 >= maxOf(3, state.largestArmySize + 1)
            val shouldPlay = when (difficulty) {
                BotDifficulty.LAHKA -> random.nextFloat() < 0.5f
                BotDifficulty.SREDNJA -> robberBlocksBot || canClaimArmy
                BotDifficulty.TEZKA -> robberBlocksBot || canClaimArmy || bot.totalVictoryPoints() >= 7
            }
            if (shouldPlay) {
                return ClientCommand.PlayDevCard(bot.id, DevCardType.VITEZ)
            }
        }
        return null
    }

    private fun chooseBankTrade(
        state: GameState,
        bot: PlayerState,
        canCity: Boolean,
        canSettlement: Boolean,
        canRoad: Boolean,
        difficulty: BotDifficulty
    ): ClientCommand? {
        val ratios = GameEngine.getTradeRatios(state, bot.id)
        val targets = buildList {
            if (canCity) add(BuildCosts.CITY)
            if (canSettlement) add(BuildCosts.SETTLEMENT)
            if (canRoad) add(BuildCosts.ROAD)
            if (state.devCardDeck.isNotEmpty()) add(BuildCosts.DEV_CARD)
        }

        for (goal in targets) {
            val missing = ResourceType.entries.filter { res ->
                (goal[res] ?: 0) > bot.resourceCount(res)
            }
            if (missing.size == 1) {
                val needRes = missing.first()
                val deficit = (goal[needRes] ?: 0) - bot.resourceCount(needRes)
                if (deficit == 1) {
                    val giveRes = ResourceType.entries.firstOrNull { cand ->
                        cand != needRes &&
                            bot.resourceCount(cand) - (goal[cand] ?: 0) >= ratios.getValue(cand)
                    }
                    if (giveRes != null) {
                        return ClientCommand.BankTrade(bot.id, giveRes, ratios.getValue(giveRes), needRes)
                    }
                }
            }
        }

        // If holding >7 cards and cannot spend right now, trade down to avoid robber penalty
        if (difficulty == BotDifficulty.TEZKA && bot.totalResources() > 7) {
            val bestGive = ResourceType.entries
                .filter { bot.resourceCount(it) >= ratios.getValue(it) }
                .maxByOrNull { bot.resourceCount(it) - ratios.getValue(it) }
            if (bestGive != null) {
                val want = ResourceType.entries
                    .filter { it != bestGive }
                    .minBy { bot.resourceCount(it) }
                return ClientCommand.BankTrade(bot.id, bestGive, ratios.getValue(bestGive), want)
            }
        }
        return null
    }

    private fun chooseDiscardCards(
        bot: PlayerState,
        difficulty: BotDifficulty,
        random: Random
    ): Map<ResourceType, Int> {
        val required = bot.totalResources() / 2
        val remaining = bot.surovine.toMutableMap()
        val discard = ResourceType.entries.associateWith { 0 }.toMutableMap()

        if (difficulty == BotDifficulty.LAHKA) {
            val pool = buildList {
                for ((res, count) in remaining) repeat(count) { add(res) }
            }.shuffled(random).take(required)
            for (r in pool) discard[r] = (discard[r] ?: 0) + 1
            return discard.filterValues { it > 0 }
        }

        // Priority to keep: city/settlement essentials
        val targetKeep = mapOf(
            ResourceType.ZITO to 2,
            ResourceType.RUDA to 2,
            ResourceType.LES to 1,
            ResourceType.GLINA to 1,
            ResourceType.VOLNA to 1
        )
        repeat(required) {
            val pick = ResourceType.entries
                .filter { (remaining[it] ?: 0) > 0 }
                .maxBy { res -> (remaining[res] ?: 0) - (targetKeep[res] ?: 0) }
            remaining[pick] = (remaining[pick] ?: 0) - 1
            discard[pick] = (discard[pick] ?: 0) + 1
        }
        return discard.filterValues { it > 0 }
    }

    private fun evaluateIncomingTrade(
        state: GameState,
        bot: PlayerState,
        difficulty: BotDifficulty,
        random: Random
    ): Boolean {
        val trade = state.activeTradeOffer ?: return false
        if (!BuildCosts.hasResources(bot.surovine, trade.request)) return false

        val offerCount = trade.offer.values.sum()
        val requestCount = trade.request.values.sum()
        val proposerVp = state.players[trade.fromPlayerId]?.javneTockeZmage ?: 0

        if (difficulty == BotDifficulty.LAHKA) {
            return offerCount >= requestCount && random.nextFloat() < 0.65f
        }
        if (proposerVp >= 8) return false

        val afterHand = BuildCosts.addResources(
            BuildCosts.subtractResources(bot.surovine, trade.request),
            trade.offer
        )
        val beforeBuilds = countImmediateBuilds(bot.surovine)
        val afterBuilds = countImmediateBuilds(afterHand)

        return when (difficulty) {
            BotDifficulty.LAHKA -> true
            BotDifficulty.SREDNJA -> afterBuilds > beforeBuilds || (offerCount > requestCount && afterBuilds >= beforeBuilds)
            BotDifficulty.TEZKA -> afterBuilds > beforeBuilds
        }
    }

    private fun countImmediateBuilds(hand: Map<ResourceType, Int>): Int {
        var score = 0
        if (BuildCosts.hasResources(hand, BuildCosts.CITY)) score += 3
        if (BuildCosts.hasResources(hand, BuildCosts.SETTLEMENT)) score += 2
        if (BuildCosts.hasResources(hand, BuildCosts.ROAD)) score += 1
        if (BuildCosts.hasResources(hand, BuildCosts.DEV_CARD)) score += 1
        return score
    }

    private fun pickTwoNeededResources(state: GameState, bot: PlayerState): Pair<ResourceType, ResourceType> {
        val goals = listOf(BuildCosts.CITY, BuildCosts.SETTLEMENT, BuildCosts.ROAD)
        val needScores = ResourceType.entries.associateWith { res ->
            val missingScore = goals.sumOf { g -> ((g[res] ?: 0) - bot.resourceCount(res)).coerceAtLeast(0) }
            missingScore * 10 - bot.resourceCount(res)
        }
        val first = needScores.maxBy { it.value }.key
        val afterFirst = needScores.toMutableMap().apply {
            this[first] = this.getValue(first) - 10
        }
        val second = afterFirst.maxBy { it.value }.key
        return first to second
    }

    private fun pickBestMonopolyResource(state: GameState, bot: PlayerState): ResourceType {
        // Estimate board-wide production for opponents (without reading private hands)
        return ResourceType.entries.maxBy { res ->
            var oppProd = 0
            for (tile in state.tiles) {
                if (tile.type.resource != res || tile.coord == state.robber.tileCoord) continue
                val pips = tilePips(state, tile.coord)
                val oppCount = BoardTopology.tileVertices[tile.coord].orEmpty()
                    .mapNotNull { state.buildingAt(it) }
                    .filter { it.playerId != bot.id }
                    .sumOf { if (it.type == BuildingType.MESTO) 2 else 1 }
                oppProd += pips * oppCount
            }
            oppProd * 3 - bot.resourceCount(res) * 2
        }
    }

    private fun bestRoadEdge(
        state: GameState,
        botId: String,
        validEdges: Set<Int>,
        difficulty: BotDifficulty
    ): Int {
        val currentLongest = LongestRoadCalculator.calculate(botId, state.roads, state.buildings)
        return validEdges.maxBy { edgeId ->
            val edge = BoardTopology.edges.getValue(edgeId)
            val openVertexBonus = listOf(edge.v1, edge.v2).sumOf { vId ->
                val vInfo = BoardTopology.vertices.getValue(vId)
                val isFree = state.buildingAt(vId) == null && vInfo.adjacentVertices.none { state.buildingAt(it) != null }
                if (isFree) scoreVertex(state, botId, vId, difficulty) else 0.0
            }
            val lengthGain = if (difficulty == BotDifficulty.TEZKA) {
                val simLen = LongestRoadCalculator.calculate(botId, state.roads + Road(edgeId, botId), state.buildings)
                (simLen - currentLongest) * 4.5
            } else {
                0.0
            }
            openVertexBonus + lengthGain
        }
    }

    private fun scoreVertex(
        state: GameState,
        botId: String,
        vertexId: Int,
        difficulty: BotDifficulty
    ): Double {
        val vInfo = BoardTopology.vertices.getValue(vertexId)
        val adjTiles = vInfo.adjacentTiles
        val pips = adjTiles.sumOf { tilePips(state, it) }.toDouble()
        val distinctRes = adjTiles.mapNotNull { state.tileAt(it)?.type?.resource }.distinct().size
        var score = pips + distinctRes * 1.4

        if (difficulty == BotDifficulty.TEZKA) {
            val ownedRes = state.buildings
                .filter { it.playerId == botId }
                .flatMap { BoardTopology.vertices.getValue(it.vertexId).adjacentTiles }
                .mapNotNull { state.tileAt(it)?.type?.resource }
                .toSet()
            val newRes = adjTiles.mapNotNull { state.tileAt(it)?.type?.resource }.count { it !in ownedRes }
            score += newRes * 1.8

            val port = state.ports.firstOrNull { vertexId in it.vertexIds }
            if (port != null) {
                score += if (port.type.resource == null) 1.5 else 2.0
            }
        }
        return score
    }

    private fun vertexPipSum(state: GameState, vertexId: Int): Int =
        BoardTopology.vertices.getValue(vertexId).adjacentTiles.sumOf { tilePips(state, it) }

    private fun tilePips(state: GameState, coord: HexCoord): Int {
        val token = state.tileAt(coord)?.numberToken ?: return 0
        return (6 - abs(7 - token)).coerceAtLeast(1)
    }
}
