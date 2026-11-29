package si.otoknaseljencev.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import si.otoknaseljencev.shared.engine.EngineResult
import si.otoknaseljencev.shared.engine.GameEngine
import si.otoknaseljencev.shared.model.BuildIntent
import si.otoknaseljencev.shared.model.DevCardInHand
import si.otoknaseljencev.shared.model.DevCardType
import si.otoknaseljencev.shared.model.HexCoord
import si.otoknaseljencev.shared.model.PlayerColor
import si.otoknaseljencev.shared.model.ResourceType
import si.otoknaseljencev.shared.protocol.ClientCommand
import si.otoknaseljencev.shared.protocol.DevCardParams
import si.otoknaseljencev.shared.protocol.ProtocolJson
import si.otoknaseljencev.shared.protocol.ServerMessage
import si.otoknaseljencev.shared.protocol.StateProjector
import kotlin.random.Random

class ProtocolSerializationTest {

    @Test
    fun clientCommandsRoundTripThroughJson() {
        val commands: List<ClientCommand> = listOf(
            ClientCommand.JoinGame("Luka", PlayerColor.ZELENA, null),
            ClientCommand.RollDice("p_1"),
            ClientCommand.DiscardCards("p_1", mapOf(ResourceType.LES to 2, ResourceType.ZITO to 1)),
            ClientCommand.MoveRobber("p_1", HexCoord(1, -1), "p_2"),
            ClientCommand.BuildRoad("p_1", 12),
            ClientCommand.BuildSettlement("p_1", 8),
            ClientCommand.UpgradeToCity("p_1", 8),
            ClientCommand.BuyDevCard("p_1"),
            ClientCommand.PlayDevCard("p_1", DevCardType.LETO_OBILJA, DevCardParams(ResourceType.RUDA, ResourceType.VOLNA)),
            ClientCommand.ProposeTrade("p_1", mapOf(ResourceType.LES to 1), mapOf(ResourceType.GLINA to 1)),
            ClientCommand.RespondTrade("tr_1", "p_2", true),
            ClientCommand.BankTrade("p_1", ResourceType.ZITO, 4, ResourceType.RUDA),
            ClientCommand.EndTurn("p_1")
        )

        for (cmd in commands) {
            val encoded = ProtocolJson.encodeToString(ClientCommand.serializer(), cmd)
            val decoded = ProtocolJson.decodeFromString(ClientCommand.serializer(), encoded)
            assertEquals(cmd, decoded)
        }
    }

    @Test
    fun publicBoardUpdateDoesNotLeakPrivateHands() {
        var state = GameEngine.createLobbyState()
        val (s1, p1) = GameEngine.addOrUpdatePlayer(state, "Maja", PlayerColor.RDECA)!!
        val (s2, p2) = GameEngine.addOrUpdatePlayer(s1, "Tina", PlayerColor.MODRA)!!
        state = (GameEngine.startGame(s2, Random(7)) as EngineResult.Success).state

        state = state.copy(
            players = state.players + (p1 to state.players.getValue(p1).copy(
                surovine = ResourceType.entries.associateWith { 3 },
                razvojneKarte = listOf(DevCardInHand("secret_vp_id", DevCardType.TOCKA_ZMAGE, 0)),
                skriteTockeZmage = 1
            ))
        )

        val publicUpdate = StateProjector.toPublicUpdate(state)
        val publicJson = ProtocolJson.encodeToString(ServerMessage.serializer(), publicUpdate)
        assertFalse(publicJson.contains("secret_vp_id"))
        assertFalse(publicJson.contains("TOCKA_ZMAGE"))

        val privateHand = StateProjector.toPrivateHand(state, p1)!!
        assertEquals(1, privateHand.skriteTockeZmage)
        assertEquals(1, privateHand.razvojneKarte.size)
        val privateJson = ProtocolJson.encodeToString(ServerMessage.serializer(), privateHand)
        assertTrue(privateJson.contains("secret_vp_id"))
        assertEquals(0, StateProjector.toPrivateHand(state, p2)!!.razvojneKarte.size)
    }

    @Test
    fun shortTypeDiscriminatorsAndBrowserJsonPayloadsWork() {
        val rollEncoded = ProtocolJson.encodeToString(ClientCommand.serializer(), ClientCommand.RollDice("p_1"))
        assertTrue(rollEncoded.contains("\"type\":\"RollDice\""))
        assertFalse(rollEncoded.contains("si.otoknaseljencev"))

        val errEncoded = ProtocolJson.encodeToString(ServerMessage.serializer(), ServerMessage.ActionError("Napaka"))
        assertTrue(errEncoded.contains("\"type\":\"ActionError\""))

        val jsPayloads = listOf(
            """{"type":"JoinGame","playerName":"Eva","preferredColor":"MODRA","playerId":null}""" to
                ClientCommand.JoinGame("Eva", PlayerColor.MODRA, null),
            """{"type":"RollDice","playerId":"p_1"}""" to
                ClientCommand.RollDice("p_1"),
            """{"type":"SelectBuildIntent","playerId":"p_1","intent":"SETTLEMENT"}""" to
                ClientCommand.SelectBuildIntent("p_1", BuildIntent.SETTLEMENT),
            """{"type":"PlayDevCard","playerId":"p_1","cardType":"LETO_OBILJA","params":{"resource1":"LES","resource2":"RUDA"}}""" to
                ClientCommand.PlayDevCard("p_1", DevCardType.LETO_OBILJA, DevCardParams(ResourceType.LES, ResourceType.RUDA)),
            """{"type":"BankTrade","playerId":"p_1","giveResource":"ZITO","giveCount":3,"receiveResource":"VOLNA"}""" to
                ClientCommand.BankTrade("p_1", ResourceType.ZITO, 3, ResourceType.VOLNA),
            """{"type":"ProposeTrade","fromPlayerId":"p_1","offer":{"LES":1},"request":{"GLINA":2}}""" to
                ClientCommand.ProposeTrade("p_1", mapOf(ResourceType.LES to 1), mapOf(ResourceType.GLINA to 2)),
            """{"type":"RespondTrade","tradeId":"tr_1","playerId":"p_2","accepted":false}""" to
                ClientCommand.RespondTrade("tr_1", "p_2", false),
            """{"type":"DiscardCards","playerId":"p_1","cards":{"LES":2,"ZITO":2}}""" to
                ClientCommand.DiscardCards("p_1", mapOf(ResourceType.LES to 2, ResourceType.ZITO to 2)),
            """{"type":"EndTurn","playerId":"p_1"}""" to
                ClientCommand.EndTurn("p_1")
        )

        for ((raw, expected) in jsPayloads) {
            assertEquals(expected, ProtocolJson.decodeFromString(ClientCommand.serializer(), raw))
        }
    }
}
