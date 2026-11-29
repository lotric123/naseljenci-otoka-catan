package si.otoknaseljencev.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import si.otoknaseljencev.shared.engine.BotEngine
import si.otoknaseljencev.shared.engine.EngineResult
import si.otoknaseljencev.shared.engine.GameEngine
import si.otoknaseljencev.shared.model.BotDifficulty
import si.otoknaseljencev.shared.model.GamePhase
import si.otoknaseljencev.shared.model.PlayerColor
import si.otoknaseljencev.shared.model.ResourceType
import si.otoknaseljencev.shared.protocol.ClientCommand
import kotlin.random.Random

class BotEngineTest {

    @Test
    fun threeBotsPlayThroughSetupAndMainTurnsWithoutInvalidMoves() {
        val rng = Random(2026)
        var state = GameEngine.createLobbyState()
        state = GameEngine.addBotPlayer(state, BotDifficulty.LAHKA, PlayerColor.RDECA)!!.first
        state = GameEngine.addBotPlayer(state, BotDifficulty.SREDNJA, PlayerColor.MODRA)!!.first
        state = GameEngine.addBotPlayer(state, BotDifficulty.TEZKA, PlayerColor.ZELENA)!!.first

        state = (GameEngine.startGame(state, rng) as EngineResult.Success).state

        var steps = 0
        while (state.phase != GamePhase.KONEC_IGRE && steps < 400) {
            val actingBot = when {
                state.phase == GamePhase.CAKANJE_NA_ODLAGANJE -> state.pendingDiscardPlayerIds.first()
                state.activeTradeOffer != null -> {
                    val offer = state.activeTradeOffer
                    state.turnOrder.firstOrNull { offer != null && it != offer.fromPlayerId && it !in offer.declinedByPlayerIds }
                }
                else -> state.activePlayerId
            } ?: break

            val cmd = BotEngine.decideNextCommand(state, actingBot, rng)
            assertNotNull("Bot $actingBot returned null command in phase ${state.phase}", cmd)
            val res = GameEngine.applyCommand(state, cmd!!, rng)
            assertTrue("Bot command $cmd failed: ${(res as? EngineResult.Failure)?.reasonSl}", res is EngineResult.Success)
            state = (res as EngineResult.Success).state
            steps++
        }

        assertTrue("Game did not progress past turn 5", state.turnNumber >= 5 || state.phase == GamePhase.KONEC_IGRE)
        assertTrue("Expected buildings beyond initial 6 setup settlements", state.buildings.size >= 6)
    }

    @Test
    fun botDiscardsExactHalfOnSevenAndEvaluatesTradeOffers() {
        val rng = Random(7)
        var state = GameEngine.createLobbyState()
        val (s1, humanId) = GameEngine.addOrUpdatePlayer(state, "Ana", PlayerColor.RDECA)!!
        val (s2, botId) = GameEngine.addBotPlayer(s1, BotDifficulty.TEZKA, PlayerColor.MODRA)!!
        state = (GameEngine.startGame(s2, rng) as EngineResult.Success).state

        // Complete setup via BotEngine for bot and valid picks for human
        while (state.phase == GamePhase.ZACETNA_POSTAVITEV_NASELJA || state.phase == GamePhase.ZACETNA_POSTAVITEV_CESTE) {
            val active = state.activePlayerId!!
            val cmd = if (active == botId) {
                BotEngine.decideNextCommand(state, botId, rng)!!
            } else if (state.phase == GamePhase.ZACETNA_POSTAVITEV_NASELJA) {
                ClientCommand.BuildSettlement(active, GameEngine.getValidSettlementVertices(state, active).first())
            } else {
                ClientCommand.BuildRoad(active, GameEngine.getValidRoadEdges(state, active).first())
            }
            state = (GameEngine.applyCommand(state, cmd, rng) as EngineResult.Success).state
        }

        // Give bot 9 cards -> roll 7 -> bot must discard 4 cards
        state = state.copy(
            phase = GamePhase.MET_KOCK,
            activePlayerIndex = state.turnOrder.indexOf(humanId),
            players = state.players + (botId to state.players.getValue(botId).copy(
                surovine = mapOf(
                    ResourceType.LES to 4,
                    ResourceType.GLINA to 3,
                    ResourceType.VOLNA to 2,
                    ResourceType.ZITO to 0,
                    ResourceType.RUDA to 0
                )
            ))
        )
        state = (GameEngine.applyCommand(state, ClientCommand.RollDice(humanId), forcedDice = 3 to 4) as EngineResult.Success).state
        assertEquals(GamePhase.CAKANJE_NA_ODLAGANJE, state.phase)
        assertTrue(botId in state.pendingDiscardPlayerIds)

        val discardCmd = BotEngine.decideNextCommand(state, botId, rng)
        assertTrue(discardCmd is ClientCommand.DiscardCards)
        state = (GameEngine.applyCommand(state, discardCmd!!) as EngineResult.Success).state
        assertEquals(5, state.players.getValue(botId).totalResources())
        assertEquals(GamePhase.PREMIK_ROPARJA, state.phase)

        // Move robber, then human proposes a trade that gives bot ZITO+RUDA to unlock a city vs bad trade
        state = (GameEngine.applyCommand(
            state,
            ClientCommand.MoveRobber(humanId, GameEngine.getValidRobberTiles(state).first(), null)
        ) as EngineResult.Success).state

        // Give bot 2 ZITO + 2 RUDA + 1 LES, human offers 1 RUDA for 1 LES -> bot unlocks CITY and accepts!
        state = state.copy(
            players = state.players +
                (humanId to state.players.getValue(humanId).copy(
                    surovine = ResourceType.entries.associateWith { if (it == ResourceType.RUDA) 1 else 0 }
                )) +
                (botId to state.players.getValue(botId).copy(
                    surovine = mapOf(
                        ResourceType.LES to 1,
                        ResourceType.GLINA to 0,
                        ResourceType.VOLNA to 0,
                        ResourceType.ZITO to 2,
                        ResourceType.RUDA to 2
                    )
                ))
        )
        state = (GameEngine.applyCommand(
            state,
            ClientCommand.ProposeTrade(humanId, mapOf(ResourceType.RUDA to 1), mapOf(ResourceType.LES to 1))
        ) as EngineResult.Success).state

        val tradeResp = BotEngine.decideNextCommand(state, botId, rng) as ClientCommand.RespondTrade
        assertTrue(tradeResp.accepted)

        // If bot only has 1 LES and human requests 2 LES -> bot cannot afford & declines
        val stateAfterDeclineTest = (GameEngine.applyCommand(state, ClientCommand.CancelTrade(humanId)) as EngineResult.Success).state.let { s ->
            s.copy(
                players = s.players + (humanId to s.players.getValue(humanId).copy(
                    surovine = ResourceType.entries.associateWith { if (it == ResourceType.VOLNA) 1 else 0 }
                ))
            )
        }
        val badTradeState = (GameEngine.applyCommand(
            stateAfterDeclineTest,
            ClientCommand.ProposeTrade(humanId, mapOf(ResourceType.VOLNA to 1), mapOf(ResourceType.RUDA to 2))
        ) as EngineResult.Success).state
        val badResp = BotEngine.decideNextCommand(badTradeState, botId, rng) as ClientCommand.RespondTrade
        assertFalse(badResp.accepted)
    }
}
