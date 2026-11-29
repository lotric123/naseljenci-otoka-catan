package si.otoknaseljencev.tablet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import si.otoknaseljencev.shared.engine.BuildCosts
import si.otoknaseljencev.shared.engine.GameEngine
import si.otoknaseljencev.shared.model.BuildIntent
import si.otoknaseljencev.shared.model.BuildingType
import si.otoknaseljencev.shared.model.DevCardType
import si.otoknaseljencev.shared.model.GamePhase
import si.otoknaseljencev.shared.model.GameState
import si.otoknaseljencev.shared.model.PlayerState
import si.otoknaseljencev.shared.model.ResourceType
import si.otoknaseljencev.shared.protocol.ClientCommand
import si.otoknaseljencev.shared.protocol.DevCardParams

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LocalPlayerControlDialog(
    state: GameState,
    initialPlayerId: String?,
    onCommand: (ClientCommand) -> Unit,
    onDismiss: () -> Unit
) {
    val humanPlayers = remember(state.players, state.turnOrder) {
        state.turnOrder.mapNotNull { state.players[it] }.filter { !it.isBot }
    }

    val defaultSelectedId = remember(initialPlayerId, state.phase, state.pendingDiscardPlayerIds, state.activePlayerId) {
        when {
            initialPlayerId != null && state.players[initialPlayerId]?.isBot == false -> initialPlayerId
            state.phase == GamePhase.CAKANJE_NA_ODLAGANJE ->
                humanPlayers.firstOrNull { it.id in state.pendingDiscardPlayerIds }?.id
                    ?: humanPlayers.firstOrNull()?.id
            state.activePlayer?.isBot == false -> state.activePlayerId
            else -> humanPlayers.firstOrNull()?.id
        }
    }

    var selectedPlayerId by remember(defaultSelectedId) { mutableStateOf(defaultSelectedId) }
    val selectedPlayer = selectedPlayerId?.let { state.players[it] } ?: humanPlayers.firstOrNull()

    var showTradePanel by remember { mutableStateOf(false) }
    var pendingDevCardPrompt by remember { mutableStateOf<DevCardType?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .widthIn(max = 760.dp)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Kontrolnik igralca na tablici",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                if (humanPlayers.size > 1) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        humanPlayers.forEach { p ->
                            val needsDiscard = p.id in state.pendingDiscardPlayerIds
                            val isTurn = p.id == state.activePlayerId
                            val suffix = when {
                                needsDiscard -> " (Odloži!)"
                                isTurn -> " •"
                                else -> ""
                            }
                            FilterChip(
                                selected = selectedPlayer?.id == p.id,
                                onClick = {
                                    selectedPlayerId = p.id
                                    showTradePanel = false
                                    pendingDevCardPrompt = null
                                },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(Color(p.barva.colorHex))
                                    )
                                },
                                label = { Text("${p.ime}$suffix") }
                            )
                        }
                    }
                }
            }
        },
        text = {
            if (selectedPlayer == null) {
                Text("V igri ni človeškega igralca.")
            } else {
                val isMyTurn = state.activePlayerId == selectedPlayer.id
                val activeName = state.activePlayer?.ime ?: "-"

                Column(
                    modifier = Modifier
                        .heightIn(max = 480.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 1. Player Header Card
                    LocalPlayerHeaderCard(
                        player = selectedPlayer,
                        isMyTurn = isMyTurn,
                        activePlayerName = activeName
                    )

                    // 2. Mandatory Discard Panel (when 7 was rolled)
                    if (state.phase == GamePhase.CAKANJE_NA_ODLAGANJE && selectedPlayer.id in state.pendingDiscardPlayerIds) {
                        LocalDiscardPanel(
                            player = selectedPlayer,
                            onConfirm = { cards ->
                                onCommand(ClientCommand.DiscardCards(selectedPlayer.id, cards))
                            }
                        )
                    }

                    // 3. Incoming Trade Offer Panel
                    val offer = state.activeTradeOffer
                    if (offer != null && offer.fromPlayerId != selectedPlayer.id && selectedPlayer.id !in offer.declinedByPlayerIds) {
                        val proposerName = state.players[offer.fromPlayerId]?.ime ?: "Soigralec"
                        LocalIncomingTradePanel(
                            proposerName = proposerName,
                            offer = offer.offer,
                            request = offer.request,
                            myHand = selectedPlayer.surovine,
                            onAccept = { onCommand(ClientCommand.RespondTrade(offer.id, selectedPlayer.id, true)) },
                            onDecline = { onCommand(ClientCommand.RespondTrade(offer.id, selectedPlayer.id, false)) }
                        )
                    }

                    // 4. Colorful Resource Cards
                    Text(
                        text = "Surovine v roki (${selectedPlayer.totalResources()})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    LocalResourceCardsRow(resources = selectedPlayer.surovine)

                    // 5. Turn Actions (if selected player is active)
                    if (isMyTurn && state.phase != GamePhase.KONEC_IGRE) {
                        LocalTurnActionsCard(
                            state = state,
                            player = selectedPlayer,
                            showTradePanel = showTradePanel,
                            onToggleTrade = { showTradePanel = !showTradePanel },
                            onCommand = onCommand,
                            onCloseForBoardTap = onDismiss
                        )
                    }

                    // 6. Development Cards in Hand
                    Text(
                        text = "Razvojne karte (${selectedPlayer.razvojneKarte.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    LocalDevCardsSection(
                        player = selectedPlayer,
                        currentTurn = state.turnNumber,
                        canPlayAny = isMyTurn &&
                            (state.phase == GamePhase.MET_KOCK || state.phase == GamePhase.GLAVNA_FAZA) &&
                            !state.playedDevCardThisTurn,
                        pendingPickerType = pendingDevCardPrompt,
                        onRequestPlay = { cardType ->
                            if (cardType == DevCardType.LETO_OBILJA || cardType == DevCardType.MONOPOL) {
                                pendingDevCardPrompt = cardType
                            } else {
                                onCommand(ClientCommand.PlayDevCard(selectedPlayer.id, cardType))
                                if (cardType == DevCardType.VITEZ || cardType == DevCardType.GRADNJA_CEST) {
                                    onDismiss()
                                }
                            }
                        },
                        onConfirmPicker = { cardType, params ->
                            pendingDevCardPrompt = null
                            onCommand(ClientCommand.PlayDevCard(selectedPlayer.id, cardType, params))
                        },
                        onCancelPicker = { pendingDevCardPrompt = null }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Zapri")
            }
        }
    )
}

@Composable
private fun LocalPlayerHeaderCard(
    player: PlayerState,
    isMyTurn: Boolean,
    activePlayerName: String
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isMyTurn) Color(0xFF17271C) else MaterialTheme.colorScheme.surfaceVariant
        ),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isMyTurn) 2.dp else 1.dp,
                color = if (isMyTurn) Color(0xFF81C784) else Color.White.copy(alpha = 0.12f),
                shape = RoundedCornerShape(14.dp)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color(player.barva.colorHex))
                        .border(1.5.dp, Color.White, CircleShape)
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = player.ime,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Točke: ${player.totalVictoryPoints()} / 10 (javne ${player.javneTockeZmage} + skrite ${player.skriteTockeZmage}) • Vitezi: ${player.odigraniVitezi}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Surface(
                color = if (isMyTurn) Color(0xFF2E7D32) else Color(0xFF263238),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = if (isMyTurn) "NA VRSTI SI" else "Na vrsti: $activePlayerName",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun LocalResourceCardsRow(resources: Map<ResourceType, Int>) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ResourceType.entries.forEach { res ->
            val count = resources[res] ?: 0
            Card(
                modifier = Modifier.weight(1f),
                colors = CardDefaults.cardColors(containerColor = resourceBgColor(res)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = count.toString(),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                    Text(
                        text = res.labelSl,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.92f)
                    )
                }
            }
        }
    }
}

@Composable
private fun LocalDiscardPanel(
    player: PlayerState,
    onConfirm: (Map<ResourceType, Int>) -> Unit
) {
    val required = player.totalResources() / 2
    val selected = remember(player.id, player.surovine) { mutableStateMapOf<ResourceType, Int>() }
    val currentSum = ResourceType.entries.sumOf { selected[it] ?: 0 }

    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF331C1C)),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, Color(0xFFEF5350), RoundedCornerShape(14.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Vržena je bila 7 – odloži $required kart ($currentSum / $required)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFFFCDD2)
            )
            ResourceType.entries.forEach { res ->
                val have = player.resourceCount(res)
                if (have > 0) {
                    val chosen = selected[res] ?: 0
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${res.labelSl} (imaš $have)")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(
                                onClick = { if (chosen > 0) selected[res] = chosen - 1 },
                                enabled = chosen > 0
                            ) { Text("-") }
                            Text(
                                text = " $chosen ",
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                            OutlinedButton(
                                onClick = { if (chosen < have && currentSum < required) selected[res] = chosen + 1 },
                                enabled = chosen < have && currentSum < required
                            ) { Text("+") }
                        }
                    }
                }
            }
            Button(
                onClick = { onConfirm(selected.toMap()) },
                enabled = currentSum == required,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Potrdi odlaganje")
            }
        }
    }
}

@Composable
private fun LocalIncomingTradePanel(
    proposerName: String,
    offer: Map<ResourceType, Int>,
    request: Map<ResourceType, Int>,
    myHand: Map<ResourceType, Int>,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    val canAccept = BuildCosts.hasResources(myHand, request)
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1A2C38)),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Trgovinska ponudba: $proposerName",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text("Ponudnik daje: ${formatResMap(offer)}", color = Color(0xFF81C784))
            Text("Ponudnik zahteva: ${formatResMap(request)}", color = Color(0xFFFFB74D))
            if (!canAccept) {
                Text(
                    text = "Nimaš dovolj zahtevanih surovin za sprejem.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onDecline, modifier = Modifier.weight(1f)) {
                    Text("Zavrni")
                }
                Button(onClick = onAccept, enabled = canAccept, modifier = Modifier.weight(1f)) {
                    Text("Sprejmi")
                }
            }
        }
    }
}

@Composable
private fun LocalTurnActionsCard(
    state: GameState,
    player: PlayerState,
    showTradePanel: Boolean,
    onToggleTrade: () -> Unit,
    onCommand: (ClientCommand) -> Unit,
    onCloseForBoardTap: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Akcije na potezi (${state.phase.labelSl})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            if (state.phase == GamePhase.MET_KOCK) {
                Button(
                    onClick = { onCommand(ClientCommand.RollDice(player.id)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("Vrzi kocki", fontWeight = FontWeight.Bold)
                }
            }

            if (state.phase == GamePhase.GLAVNA_FAZA) {
                val myRoads = state.roads.count { it.playerId == player.id }
                val mySettlements = state.buildings.count { it.playerId == player.id && it.type == BuildingType.NASELJE }
                val myCities = state.buildings.count { it.playerId == player.id && it.type == BuildingType.MESTO }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LocalBuildTileButton(
                        title = "Cesta ($myRoads/${BuildCosts.MAX_ROADS})",
                        cost = "1 Les, 1 Glina",
                        enabled = BuildCosts.hasResources(player.surovine, BuildCosts.ROAD),
                        active = state.activeBuildIntent == BuildIntent.ROAD,
                        onClick = {
                            onCommand(ClientCommand.SelectBuildIntent(player.id, BuildIntent.ROAD))
                            onCloseForBoardTap()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    LocalBuildTileButton(
                        title = "Naselje ($mySettlements/${BuildCosts.MAX_SETTLEMENTS})",
                        cost = "1 Les, 1 Glina, 1 Volna, 1 Žito",
                        enabled = BuildCosts.hasResources(player.surovine, BuildCosts.SETTLEMENT),
                        active = state.activeBuildIntent == BuildIntent.SETTLEMENT,
                        onClick = {
                            onCommand(ClientCommand.SelectBuildIntent(player.id, BuildIntent.SETTLEMENT))
                            onCloseForBoardTap()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LocalBuildTileButton(
                        title = "Mesto ($myCities/${BuildCosts.MAX_CITIES})",
                        cost = "2 Žito, 3 Ruda",
                        enabled = BuildCosts.hasResources(player.surovine, BuildCosts.CITY),
                        active = state.activeBuildIntent == BuildIntent.CITY,
                        onClick = {
                            onCommand(ClientCommand.SelectBuildIntent(player.id, BuildIntent.CITY))
                            onCloseForBoardTap()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    LocalBuildTileButton(
                        title = "Razvojna karta (${state.devCardDeck.size})",
                        cost = "1 Volna, 1 Žito, 1 Ruda",
                        enabled = BuildCosts.hasResources(player.surovine, BuildCosts.DEV_CARD) && state.devCardDeck.isNotEmpty(),
                        active = false,
                        onClick = { onCommand(ClientCommand.BuyDevCard(player.id)) },
                        modifier = Modifier.weight(1f)
                    )
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val myOffer = state.activeTradeOffer
                    if (myOffer != null && myOffer.fromPlayerId == player.id) {
                        OutlinedButton(
                            onClick = { onCommand(ClientCommand.CancelTrade(player.id)) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Prekliči ponudbo")
                        }
                    } else {
                        OutlinedButton(
                            onClick = onToggleTrade,
                            enabled = state.activeTradeOffer == null,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (showTradePanel) "Skrij trgovanje" else "Trgovanje")
                        }
                    }

                    Button(
                        onClick = { onCommand(ClientCommand.EndTurn(player.id)) },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF2E7D32),
                            contentColor = Color.White
                        )
                    ) {
                        Text("Končaj krog", fontWeight = FontWeight.Bold)
                    }
                }

                if (showTradePanel && state.activeTradeOffer == null) {
                    LocalTradePanel(
                        state = state,
                        player = player,
                        onBankTrade = { give, ratio, get ->
                            onCommand(ClientCommand.BankTrade(player.id, give, ratio, get))
                        },
                        onProposeTrade = { offer, req ->
                            onCommand(ClientCommand.ProposeTrade(player.id, offer, req))
                            onToggleTrade()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun LocalBuildTileButton(
    title: String,
    cost: String,
    enabled: Boolean,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(58.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (active) Color(0xFF2E3A24) else MaterialTheme.colorScheme.surface
        )
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (active) Color(0xFFFFD54F) else Color.Unspecified
            )
            Text(
                text = cost,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocalTradePanel(
    state: GameState,
    player: PlayerState,
    onBankTrade: (ResourceType, Int, ResourceType) -> Unit,
    onProposeTrade: (Map<ResourceType, Int>, Map<ResourceType, Int>) -> Unit
) {
    var tabIndex by remember { mutableIntStateOf(0) }
    var bankGive by remember { mutableStateOf(ResourceType.LES) }
    var bankGet by remember { mutableStateOf(ResourceType.GLINA) }
    val offerMap = remember(player.id) { mutableStateMapOf<ResourceType, Int>() }
    val requestMap = remember(player.id) { mutableStateMapOf<ResourceType, Int>() }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PrimaryTabRow(selectedTabIndex = tabIndex) {
                Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text("Banka") })
                Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text("Soigralci") })
            }

            if (tabIndex == 0) {
                val ratios = GameEngine.getTradeRatios(state, player.id)
                val ratio = ratios.getValue(bankGive)
                Text("Daj ($ratio:1):", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ResourceType.entries.forEach { res ->
                        FilterChip(
                            selected = bankGive == res,
                            onClick = { bankGive = res },
                            label = { Text("${res.labelSl} (${ratios.getValue(res)}:1)") }
                        )
                    }
                }
                Text("Prejmi (1x):", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ResourceType.entries.forEach { res ->
                        FilterChip(
                            selected = bankGet == res,
                            onClick = { bankGet = res },
                            label = { Text(res.labelSl) }
                        )
                    }
                }
                Button(
                    onClick = { onBankTrade(bankGive, ratio, bankGet) },
                    enabled = bankGive != bankGet && player.resourceCount(bankGive) >= ratio,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Zamenjaj ${ratio}x ${bankGive.labelSl} za 1x ${bankGet.labelSl}")
                }
            } else {
                Text("Ponudiš:", style = MaterialTheme.typography.labelLarge, color = Color(0xFF81C784))
                ResourceType.entries.forEach { res ->
                    val have = player.resourceCount(res)
                    val qty = (offerMap[res] ?: 0).coerceAtMost(have)
                    if (have > 0) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${res.labelSl} (imaš $have)")
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { if (qty > 0) offerMap[res] = qty - 1 }, enabled = qty > 0) { Text("-") }
                                Text("$qty", fontWeight = FontWeight.Bold)
                                TextButton(onClick = { if (qty < have) offerMap[res] = qty + 1 }, enabled = qty < have) { Text("+") }
                            }
                        }
                    }
                }
                Text("Zahtevaš:", style = MaterialTheme.typography.labelLarge, color = Color(0xFFFFB74D))
                ResourceType.entries.forEach { res ->
                    val qty = requestMap[res] ?: 0
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(res.labelSl)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { if (qty > 0) requestMap[res] = qty - 1 }, enabled = qty > 0) { Text("-") }
                            Text("$qty", fontWeight = FontWeight.Bold)
                            TextButton(onClick = { requestMap[res] = qty + 1 }) { Text("+") }
                        }
                    }
                }
                val hasOffer = offerMap.values.any { it > 0 }
                val hasReq = requestMap.values.any { it > 0 }
                Button(
                    onClick = { onProposeTrade(offerMap.toMap(), requestMap.toMap()) },
                    enabled = hasOffer && hasReq,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Pošlji ponudbo soigralcem")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocalDevCardsSection(
    player: PlayerState,
    currentTurn: Int,
    canPlayAny: Boolean,
    pendingPickerType: DevCardType?,
    onRequestPlay: (DevCardType) -> Unit,
    onConfirmPicker: (DevCardType, DevCardParams) -> Unit,
    onCancelPicker: () -> Unit
) {
    if (player.razvojneKarte.isEmpty()) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Nimaš razvojnih kart.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(14.dp)
            )
        }
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        player.razvojneKarte.forEach { card ->
            val isVpCard = card.type == DevCardType.TOCKA_ZMAGE
            val boughtThisTurn = card.boughtOnTurn >= currentTurn
            val playable = canPlayAny && !isVpCard && !boughtThisTurn

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 10.dp)
                    ) {
                        Text(
                            text = card.type.titleSl,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = card.type.descriptionSl,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (boughtThisTurn && !isVpCard) {
                            Text(
                                text = "Kupljena v tem krogu (na voljo v naslednjem)",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFFFB74D)
                            )
                        }
                    }

                    if (!isVpCard) {
                        Button(
                            onClick = { onRequestPlay(card.type) },
                            enabled = playable
                        ) {
                            Text("Odigraj")
                        }
                    }
                }
            }
        }

        if (pendingPickerType != null) {
            var r1 by remember(pendingPickerType) { mutableStateOf(ResourceType.LES) }
            var r2 by remember(pendingPickerType) { mutableStateOf(ResourceType.GLINA) }
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E2D3A)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${pendingPickerType.titleSl} – izberi surovine",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ResourceType.entries.forEach { res ->
                            FilterChip(selected = r1 == res, onClick = { r1 = res }, label = { Text(res.labelSl) })
                        }
                    }
                    if (pendingPickerType == DevCardType.LETO_OBILJA) {
                        Text("Druga surovina:", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ResourceType.entries.forEach { res ->
                                FilterChip(selected = r2 == res, onClick = { r2 = res }, label = { Text(res.labelSl) })
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onCancelPicker, modifier = Modifier.weight(1f)) {
                            Text("Prekliči")
                        }
                        Button(
                            onClick = {
                                val params = if (pendingPickerType == DevCardType.LETO_OBILJA) {
                                    DevCardParams(r1, r2)
                                } else {
                                    DevCardParams(resource1 = r1)
                                }
                                onConfirmPicker(pendingPickerType, params)
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Odigraj")
                        }
                    }
                }
            }
        }
    }
}

private fun resourceBgColor(res: ResourceType): Color = when (res) {
    ResourceType.LES -> Color(0xFF2D6A4F)
    ResourceType.GLINA -> Color(0xFF9C422B)
    ResourceType.VOLNA -> Color(0xFF4F8A3B)
    ResourceType.ZITO -> Color(0xFFB58316)
    ResourceType.RUDA -> Color(0xFF4B5563)
}

private fun formatResMap(map: Map<ResourceType, Int>): String =
    map.entries
        .filter { it.value > 0 }
        .joinToString(", ") { "${it.value}x ${it.key.labelSl}" }
        .ifEmpty { "Brez" }
