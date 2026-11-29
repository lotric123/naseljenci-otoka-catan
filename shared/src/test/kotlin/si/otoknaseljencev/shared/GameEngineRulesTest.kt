package si.otoknaseljencev.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import si.otoknaseljencev.shared.engine.BuildCosts
import si.otoknaseljencev.shared.engine.EngineResult
import si.otoknaseljencev.shared.engine.GameEngine
import si.otoknaseljencev.shared.model.BoardTopology
import si.otoknaseljencev.shared.model.BuildIntent
import si.otoknaseljencev.shared.model.Building
import si.otoknaseljencev.shared.model.BuildingType
import si.otoknaseljencev.shared.model.DevCardInHand
import si.otoknaseljencev.shared.model.DevCardType
import si.otoknaseljencev.shared.model.GamePhase
import si.otoknaseljencev.shared.model.GameState
import si.otoknaseljencev.shared.model.HexCoord
import si.otoknaseljencev.shared.model.PlayerColor
import si.otoknaseljencev.shared.model.Port
import si.otoknaseljencev.shared.model.PortType
import si.otoknaseljencev.shared.model.ResourceType
import si.otoknaseljencev.shared.model.Road
import si.otoknaseljencev.shared.model.Tile
import si.otoknaseljencev.shared.model.TileType
import si.otoknaseljencev.shared.protocol.ClientCommand
import si.otoknaseljencev.shared.protocol.DevCardParams
import kotlin.random.Random

class GameEngineRulesTest {

    private fun startTwoPlayerGame(): Pair<GameState, Pair<String, String>> {
        var lobby = GameEngine.createLobbyState()
        val r1 = GameEngine.addOrUpdatePlayer(lobby, "Ana", PlayerColor.RDECA)!!
        lobby = r1.first
        val p1 = r1.second
        val r2 = GameEngine.addOrUpdatePlayer(lobby, "Bor", PlayerColor.MODRA)!!
        lobby = r2.first
        val p2 = r2.second
        val started = (GameEngine.startGame(lobby, Random(42)) as EngineResult.Success).state
        val first = started.turnOrder[0]
        val second = started.turnOrder[1]
        return started to (first to second)
    }

    private fun completeSetup(initial: GameState): GameState {
        var state = initial
        // 2 players -> 4 settlements + 4 roads in snake order: p0, p1, p1, p0
        val expectedOrder = listOf(
            state.turnOrder[0],
            state.turnOrder[1],
            state.turnOrder[1],
            state.turnOrder[0]
        )
        for ((step, expectedPlayer) in expectedOrder.withIndex()) {
            assertEquals("Step $step player", expectedPlayer, state.activePlayerId)
            assertEquals(GamePhase.ZACETNA_POSTAVITEV_NASELJA, state.phase)
            val vId = GameEngine.getValidSettlementVertices(state, expectedPlayer).first()
            state = (GameEngine.applyCommand(state, ClientCommand.BuildSettlement(expectedPlayer, vId)) as EngineResult.Success).state
            assertEquals(GamePhase.ZACETNA_POSTAVITEV_CESTE, state.phase)
            val eId = GameEngine.getValidRoadEdges(state, expectedPlayer).first()
            state = (GameEngine.applyCommand(state, ClientCommand.BuildRoad(expectedPlayer, eId)) as EngineResult.Success).state
        }
        assertEquals(GamePhase.MET_KOCK, state.phase)
        assertEquals(1, state.turnNumber)
        return state
    }

    @Test
    fun setupFollowsSnakeOrderAndGrantsStartingResourcesOnSecondSettlement() {
        val (initial, order) = startTwoPlayerGame()
        val (first, second) = order
        var state = initial

        // First player places 1st settlement -> should NOT get resources yet
        val v1 = GameEngine.getValidSettlementVertices(state, first).first()
        state = (GameEngine.applyCommand(state, ClientCommand.BuildSettlement(first, v1)) as EngineResult.Success).state
        assertEquals(0, state.players.getValue(first).totalResources())

        // Distance rule: adjacent vertex to v1 must be rejected for second player
        val adjToV1 = BoardTopology.vertices.getValue(v1).adjacentVertices.first()
        val e1 = GameEngine.getValidRoadEdges(state, first).first()
        state = (GameEngine.applyCommand(state, ClientCommand.BuildRoad(first, e1)) as EngineResult.Success).state

        assertEquals(second, state.activePlayerId)
        val invalid = GameEngine.applyCommand(state, ClientCommand.BuildSettlement(second, adjToV1))
        assertTrue(invalid is EngineResult.Failure)

        // Finish full setup and verify both players have starting resources from their 2nd settlement
        val postSetup = completeSetup(initial)
        // Find vertex with 3 resource-producing tiles? At least >= 1 resource unless on coast of desert, verify exact match:
        val secondTileResourcesCount = postSetup.buildings
            .filter { it.playerId == first }
            .last()
            .let { b ->
                BoardTopology.vertices.getValue(b.vertexId).adjacentTiles.count {
                    postSetup.tileAt(it)?.type?.resource != null
                }
            }
        assertEquals(secondTileResourcesCount, postSetup.players.getValue(first).totalResources())
    }

    @Test
    fun diceRollDistributesResourcesAndRobberBlocksTile() {
        var state = completeSetup(startTwoPlayerGame().first)
        val activeId = state.activePlayerId!!

        // Craft deterministic tile & building for testing roll = 6
        val targetTile = state.tiles.first { it.type != TileType.PUSCAVA && it.coord != state.robber.tileCoord }
        val updatedTiles = state.tiles.map {
            if (it.coord == targetTile.coord) it.copy(numberToken = 6)
            else if (it.numberToken == 6) it.copy(numberToken = 11)
            else it
        }
        val testVertex = BoardTopology.tileVertices.getValue(targetTile.coord).first()
        val otherId = state.turnOrder.first { it != activeId }
        val testState = state.copy(
            tiles = updatedTiles,
            buildings = listOf(Building(testVertex, otherId, BuildingType.MESTO)),
            players = state.players.mapValues { (_, p) ->
                p.copy(surovine = ResourceType.entries.associateWith { 0 })
            }
        )

        val rolled = (GameEngine.applyCommand(
            testState,
            ClientCommand.RollDice(activeId),
            forcedDice = 3 to 3
        ) as EngineResult.Success).state

        val expectedRes = targetTile.type.resource!!
        assertEquals(2, rolled.players.getValue(otherId).resourceCount(expectedRes))

        // Move robber onto targetTile and roll 6 again -> no resources granted
        val withRobberOnTarget = rolled.copy(
            phase = GamePhase.MET_KOCK,
            robber = rolled.robber.copy(tileCoord = targetTile.coord)
        )
        val rolledBlocked = (GameEngine.applyCommand(
            withRobberOnTarget,
            ClientCommand.RollDice(activeId),
            forcedDice = 2 to 4
        ) as EngineResult.Success).state
        assertEquals(2, rolledBlocked.players.getValue(otherId).resourceCount(expectedRes))
    }

    @Test
    fun rollingSevenTriggersHalfDiscardAndRobberSteal() {
        var state = completeSetup(startTwoPlayerGame().first)
        val activeId = state.activePlayerId!!
        val otherId = state.turnOrder.first { it != activeId }

        // Give active player 9 cards (must discard floor(9/2) = 4), other player 7 cards (no discard)
        val activeRich = state.players.getValue(activeId).copy(
            surovine = mapOf(
                ResourceType.LES to 5,
                ResourceType.GLINA to 4,
                ResourceType.VOLNA to 0,
                ResourceType.ZITO to 0,
                ResourceType.RUDA to 0
            )
        )
        val otherSafe = state.players.getValue(otherId).copy(
            surovine = mapOf(
                ResourceType.LES to 7,
                ResourceType.GLINA to 0,
                ResourceType.VOLNA to 0,
                ResourceType.ZITO to 0,
                ResourceType.RUDA to 0
            )
        )
        val targetTile = state.tiles.first { it.coord != state.robber.tileCoord }
        val victimVertex = BoardTopology.tileVertices.getValue(targetTile.coord).first()

        state = state.copy(
            players = state.players + (activeId to activeRich) + (otherId to otherSafe),
            buildings = listOf(Building(victimVertex, otherId, BuildingType.NASELJE))
        )

        val afterSeven = (GameEngine.applyCommand(
            state,
            ClientCommand.RollDice(activeId),
            forcedDice = 3 to 4
        ) as EngineResult.Success).state

        assertEquals(GamePhase.CAKANJE_NA_ODLAGANJE, afterSeven.phase)
        assertEquals(setOf(activeId), afterSeven.pendingDiscardPlayerIds)

        // Wrong count (3 instead of 4) fails
        val wrongDiscard = GameEngine.applyCommand(
            afterSeven,
            ClientCommand.DiscardCards(activeId, mapOf(ResourceType.LES to 3))
        )
        assertTrue(wrongDiscard is EngineResult.Failure)

        // Exact count (4) transitions to PREMIK_ROPARJA
        val afterDiscard = (GameEngine.applyCommand(
            afterSeven,
            ClientCommand.DiscardCards(activeId, mapOf(ResourceType.LES to 2, ResourceType.GLINA to 2))
        ) as EngineResult.Success).state
        assertEquals(GamePhase.PREMIK_ROPARJA, afterDiscard.phase)
        assertEquals(5, afterDiscard.players.getValue(activeId).totalResources())

        // Move robber onto targetTile -> steals 1 LES from otherId
        val afterRobber = (GameEngine.applyCommand(
            afterDiscard,
            ClientCommand.MoveRobber(activeId, targetTile.coord, otherId),
            random = Random(1)
        ) as EngineResult.Success).state
        assertEquals(GamePhase.GLAVNA_FAZA, afterRobber.phase)
        assertEquals(targetTile.coord, afterRobber.robber.tileCoord)
        assertEquals(6, afterRobber.players.getValue(activeId).totalResources())
        assertEquals(6, afterRobber.players.getValue(otherId).totalResources())
    }

    @Test
    fun bankTradeUsesHarborRatiosAndPlayerTradeSwapsCards() {
        var state = completeSetup(startTwoPlayerGame().first)
        val activeId = state.activePlayerId!!
        val otherId = state.turnOrder.first { it != activeId }

        val portEdge = BoardTopology.coastalEdgesOrdered.first()
        val portVertices = listOf(
            BoardTopology.edges.getValue(portEdge).v1,
            BoardTopology.edges.getValue(portEdge).v2
        )
        state = state.copy(
            phase = GamePhase.GLAVNA_FAZA,
            ports = listOf(Port(0, portEdge, portVertices, PortType.LES_2_1)),
            buildings = listOf(Building(portVertices.first(), activeId, BuildingType.NASELJE)),
            players = state.players +
                (activeId to state.players.getValue(activeId).copy(
                    surovine = ResourceType.entries.associateWith { if (it == ResourceType.LES) 4 else 0 }
                )) +
                (otherId to state.players.getValue(otherId).copy(
                    surovine = ResourceType.entries.associateWith { if (it == ResourceType.RUDA) 2 else 0 }
                ))
        )

        // 2:1 LES -> ZITO succeeds
        val afterBank = (GameEngine.applyCommand(
            state,
            ClientCommand.BankTrade(activeId, ResourceType.LES, 2, ResourceType.ZITO)
        ) as EngineResult.Success).state
        assertEquals(2, afterBank.players.getValue(activeId).resourceCount(ResourceType.LES))
        assertEquals(1, afterBank.players.getValue(activeId).resourceCount(ResourceType.ZITO))

        // Propose player trade: 1 ZITO for 2 RUDA
        val proposed = (GameEngine.applyCommand(
            afterBank,
            ClientCommand.ProposeTrade(
                fromPlayerId = activeId,
                offer = mapOf(ResourceType.ZITO to 1),
                request = mapOf(ResourceType.RUDA to 2)
            )
        ) as EngineResult.Success).state
        val tradeId = proposed.activeTradeOffer!!.id

        val accepted = (GameEngine.applyCommand(
            proposed,
            ClientCommand.RespondTrade(tradeId, otherId, true)
        ) as EngineResult.Success).state
        assertNull(accepted.activeTradeOffer)
        assertEquals(2, accepted.players.getValue(activeId).resourceCount(ResourceType.RUDA))
        assertEquals(1, accepted.players.getValue(otherId).resourceCount(ResourceType.ZITO))
    }

    @Test
    fun devCardsRespectSameTurnRestrictionAndWinAtTenVictoryPoints() {
        var state = completeSetup(startTwoPlayerGame().first)
        val activeId = state.activePlayerId!!
        val player = state.players.getValue(activeId)

        // Give resources to buy a dev card in turn 1
        state = state.copy(
            phase = GamePhase.GLAVNA_FAZA,
            devCardDeck = listOf(DevCardType.VITEZ),
            players = state.players + (activeId to player.copy(
                surovine = BuildCosts.DEV_CARD,
                razvojneKarte = listOf(
                    DevCardInHand("old_knight", DevCardType.VITEZ, boughtOnTurn = 0),
                    DevCardInHand("old_knight_2", DevCardType.VITEZ, boughtOnTurn = 0)
                )
            ))
        )

        val bought = (GameEngine.applyCommand(state, ClientCommand.BuyDevCard(activeId)) as EngineResult.Success).state
        assertEquals(3, bought.players.getValue(activeId).razvojneKarte.size)

        // End turn & advance back to activeId so all 3 knights are playable across turns, or test same-turn block:
        val sameTurnState = bought.copy(
            players = bought.players + (activeId to bought.players.getValue(activeId).copy(
                razvojneKarte = listOf(DevCardInHand("new_plenty", DevCardType.LETO_OBILJA, boughtOnTurn = bought.turnNumber))
            ))
        )
        val blocked = GameEngine.applyCommand(
            sameTurnState,
            ClientCommand.PlayDevCard(activeId, DevCardType.LETO_OBILJA, DevCardParams(ResourceType.LES, ResourceType.GLINA))
        )
        assertTrue(blocked is EngineResult.Failure)

        // Verify Largest Army (+2 VP) + 4 cities (8 VP) = 10 VP triggers KONEC_IGRE
        val fourVertices = BoardTopology.vertices.keys.take(4)
        val nearWinState = state.copy(
            phase = GamePhase.GLAVNA_FAZA,
            buildings = fourVertices.map { Building(it, activeId, BuildingType.MESTO) },
            players = state.players + (activeId to state.players.getValue(activeId).copy(
                odigraniVitezi = 2,
                razvojneKarte = listOf(DevCardInHand("k3", DevCardType.VITEZ, boughtOnTurn = 0))
            ))
        )
        val won = (GameEngine.applyCommand(
            nearWinState,
            ClientCommand.PlayDevCard(activeId, DevCardType.VITEZ)
        ) as EngineResult.Success).state

        assertTrue(won.players.getValue(activeId).imaNajvecjoVojsko)
        assertEquals(10, won.players.getValue(activeId).totalVictoryPoints())
        assertEquals(GamePhase.KONEC_IGRE, won.phase)
        assertEquals(activeId, won.winnerId)
    }

    @Test
    fun roadBuildingCardGrantsTwoFreeRoadsAndUpdatesLongestRoad() {
        var state = completeSetup(startTwoPlayerGame().first)
        val activeId = state.activePlayerId!!
        val centerEdges = BoardTopology.tileEdges.getValue(HexCoord(0, 0))

        // Give active player 3 connected roads on center hex + GRADNJA_CEST card
        val existingRoads = centerEdges.take(3).map { Road(it, activeId) }
        state = state.copy(
            phase = GamePhase.GLAVNA_FAZA,
            roads = existingRoads,
            buildings = emptyList(),
            players = state.players + (activeId to state.players.getValue(activeId).copy(
                razvojneKarte = listOf(DevCardInHand("rb1", DevCardType.GRADNJA_CEST, boughtOnTurn = 0))
            ))
        )

        val afterPlay = (GameEngine.applyCommand(
            state,
            ClientCommand.PlayDevCard(activeId, DevCardType.GRADNJA_CEST)
        ) as EngineResult.Success).state
        assertEquals(GamePhase.GRADNJA_CEST_KARTA, afterPlay.phase)
        assertEquals(2, afterPlay.freeRoadsRemaining)

        val e1 = GameEngine.getValidRoadEdges(afterPlay, activeId).first { it in centerEdges }
        val afterFirst = (GameEngine.applyCommand(afterPlay, ClientCommand.BuildRoad(activeId, e1)) as EngineResult.Success).state
        assertEquals(GamePhase.GRADNJA_CEST_KARTA, afterFirst.phase)
        assertEquals(1, afterFirst.freeRoadsRemaining)

        val e2 = GameEngine.getValidRoadEdges(afterFirst, activeId).first { it in centerEdges }
        val afterSecond = (GameEngine.applyCommand(afterFirst, ClientCommand.BuildRoad(activeId, e2)) as EngineResult.Success).state
        assertEquals(GamePhase.GLAVNA_FAZA, afterSecond.phase)
        assertEquals(0, afterSecond.freeRoadsRemaining)
        assertTrue(afterSecond.players.getValue(activeId).imaNajdaljsoCesto)
        assertEquals(2, afterSecond.players.getValue(activeId).javneTockeZmage)
        assertNotNull(afterSecond.longestRoadLength)
    }

    @Test
    fun selectBuildIntentReportsSettlementLimitAndUnlocksAfterCityUpgrade() {
        var state = completeSetup(startTwoPlayerGame().first)
        val activeId = state.activePlayerId!!

        val isolatedVertices = listOf(0, 5, 10, 15, 20)
        val blockedByDistance = (isolatedVertices + isolatedVertices.flatMap {
            BoardTopology.vertices.getValue(it).adjacentVertices
        }).toSet()
        val targetVertex = BoardTopology.vertices.keys.first { it !in blockedByDistance }
        val roadToTarget = BoardTopology.vertices.getValue(targetVertex).adjacentEdges.first()
        state = state.copy(
            phase = GamePhase.GLAVNA_FAZA,
            buildings = isolatedVertices.map { Building(it, activeId, BuildingType.NASELJE) },
            roads = listOf(Road(roadToTarget, activeId)),
            players = state.players + (activeId to state.players.getValue(activeId).copy(
                surovine = mapOf(
                    ResourceType.LES to 2,
                    ResourceType.GLINA to 2,
                    ResourceType.VOLNA to 2,
                    ResourceType.ZITO to 4,
                    ResourceType.RUDA to 3
                )
            ))
        )

        val blocked = GameEngine.applyCommand(
            state,
            ClientCommand.SelectBuildIntent(activeId, BuildIntent.SETTLEMENT)
        )
        assertTrue(blocked is EngineResult.Failure)
        assertTrue((blocked as EngineResult.Failure).reasonSl.contains("največje število naselij"))

        val afterCity = (GameEngine.applyCommand(
            state,
            ClientCommand.UpgradeToCity(activeId, 0)
        ) as EngineResult.Success).state

        val unlocked = GameEngine.applyCommand(
            afterCity,
            ClientCommand.SelectBuildIntent(activeId, BuildIntent.SETTLEMENT)
        )
        assertTrue(unlocked is EngineResult.Success)
    }
}
