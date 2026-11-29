package si.otoknaseljencev.tablet.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import si.otoknaseljencev.shared.model.DiceRoll
import si.otoknaseljencev.shared.model.GamePhase
import si.otoknaseljencev.shared.model.GameState
import si.otoknaseljencev.shared.model.HexCoord
import si.otoknaseljencev.shared.model.PlayerState
import si.otoknaseljencev.shared.model.SeatPosition
import si.otoknaseljencev.shared.protocol.ClientCommand
import si.otoknaseljencev.shared.protocol.ValidBuildTargets

@Composable
fun BoardScreen(
    state: GameState,
    validTargets: ValidBuildTargets,
    undoCount: Int,
    hostError: String?,
    robberVictimPrompt: RobberVictimPrompt?,
    onVertexTap: (Int) -> Unit,
    onEdgeTap: (Int) -> Unit,
    onTileTap: (HexCoord) -> Unit,
    onConfirmRobberVictim: (String) -> Unit,
    onDismissRobberPrompt: () -> Unit,
    onUndo: () -> Unit,
    isSoundMuted: Boolean,
    onToggleSound: () -> Unit,
    onHostCommand: (ClientCommand) -> Unit,
    onReturnToLobby: () -> Unit,
    onDismissError: () -> Unit
) {
    var showFallbackDrawer by remember { mutableStateOf(false) }
    var selectedControlPlayerId by remember { mutableStateOf<String?>(null) }
    var showRulesDialog by remember { mutableStateOf(false) }

    val playersBySeat = remember(state.players) {
        SeatPosition.entries.associateWith { seat ->
            state.players.values.filter { it.smerSedenja == seat }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A2438))
    ) {
        // Main tabletop layout with 4 edge-oriented seat regions
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Edge (180° rotated)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(82.dp)
                    .padding(horizontal = 110.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                playersBySeat[SeatPosition.ZGORAJ].orEmpty().forEach { player ->
                    RotatedPlayerCard(
                        player = player,
                        isActive = player.id == state.activePlayerId,
                        seat = SeatPosition.ZGORAJ,
                        onClick = if (!player.isBot) {
                            { selectedControlPlayerId = player.id; showFallbackDrawer = true }
                        } else null,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
            }

            // Middle Row: Left Seat | Center Canvas | Right Seat
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left Edge (90° rotated)
                Column(
                    modifier = Modifier
                        .width(96.dp)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    playersBySeat[SeatPosition.LEVO].orEmpty().forEach { player ->
                        RotatedPlayerCard(
                            player = player,
                            isActive = player.id == state.activePlayerId,
                            seat = SeatPosition.LEVO,
                            onClick = if (!player.isBot) {
                                { selectedControlPlayerId = player.id; showFallbackDrawer = true }
                            } else null,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                }

                // Center Hex Board
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    HexBoardCanvas(
                        state = state,
                        validTargets = validTargets,
                        onVertexTap = onVertexTap,
                        onEdgeTap = onEdgeTap,
                        onTileTap = onTileTap,
                        modifier = Modifier.fillMaxSize()
                    )

                    // Status pill top-left inside board area
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp),
                        color = Color(0xCC0D1B2A),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text(
                                text = state.phase.labelSl,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            state.actionLog.lastOrNull()?.let { latest ->
                                Text(
                                    text = latest,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFE0E6ED)
                                )
                            }
                        }
                    }

                    // Animated Dice top-right inside board area
                    state.lastDiceRoll?.let { roll ->
                        AnimatedDiceOverlay(
                            roll = roll,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                        )
                    }

                    // Actionable prompt pill for local players (Discard on 7 / Incoming Trade)
                    val pendingHumanDiscard = if (state.phase == GamePhase.CAKANJE_NA_ODLAGANJE) {
                        state.pendingDiscardPlayerIds
                            .mapNotNull { state.players[it] }
                            .filter { !it.isBot }
                    } else emptyList()
                    val activeTrade = state.activeTradeOffer
                    if (pendingHumanDiscard.isNotEmpty()) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(8.dp)
                                .clickable {
                                    selectedControlPlayerId = pendingHumanDiscard.first().id
                                    showFallbackDrawer = true
                                },
                            color = MaterialTheme.colorScheme.error,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = "Odloži karte: ${pendingHumanDiscard.joinToString(", ") { it.ime }} (tapni)",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    } else if (activeTrade != null) {
                        val responder = state.turnOrder
                            .mapNotNull { state.players[it] }
                            .firstOrNull { !it.isBot && it.id != activeTrade.fromPlayerId && it.id !in activeTrade.declinedByPlayerIds }
                        if (responder != null) {
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(8.dp)
                                    .clickable {
                                        selectedControlPlayerId = responder.id
                                        showFallbackDrawer = true
                                    },
                                color = MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(
                                    text = "Trgovinska ponudba za ${responder.ime} (tapni)",
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }

                // Right Edge (270° rotated)
                Column(
                    modifier = Modifier
                        .width(96.dp)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    playersBySeat[SeatPosition.DESNO].orEmpty().forEach { player ->
                        RotatedPlayerCard(
                            player = player,
                            isActive = player.id == state.activePlayerId,
                            seat = SeatPosition.DESNO,
                            onClick = if (!player.isBot) {
                                { selectedControlPlayerId = player.id; showFallbackDrawer = true }
                            } else null,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                }
            }

            // Bottom Edge (0° upright)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(82.dp)
                    .padding(horizontal = 110.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                playersBySeat[SeatPosition.SPODAJ].orEmpty().forEach { player ->
                    RotatedPlayerCard(
                        player = player,
                        isActive = player.id == state.activePlayerId,
                        seat = SeatPosition.SPODAJ,
                        onClick = if (!player.isBot) {
                            { selectedControlPlayerId = player.id; showFallbackDrawer = true }
                        } else null,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
            }
        }

        // Top-Right Host Action Bar (Undo + Fallback Play + Lobby)
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { showRulesDialog = true },
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Navodila")
            }
            OutlinedButton(
                onClick = onToggleSound,
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(
                    imageVector = if (isSoundMuted) {
                        Icons.AutoMirrored.Filled.VolumeOff
                    } else {
                        Icons.AutoMirrored.Filled.VolumeUp
                    },
                    contentDescription = if (isSoundMuted) "Vklopi zvok" else "Izklopi zvok",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(if (isSoundMuted) "Tiho" else "Zvok")
            }
            OutlinedButton(
                onClick = onUndo,
                enabled = undoCount > 0,
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Razveljavi ($undoCount)")
            }
            Button(
                onClick = {
                    selectedControlPlayerId = null
                    showFallbackDrawer = true
                },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                )
            ) {
                Text("Igraj na tablici")
            }
            OutlinedButton(
                onClick = onReturnToLobby,
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Avla")
            }
        }

        // Error Banner
        if (hostError != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp),
                color = MaterialTheme.colorScheme.error,
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(text = hostError, color = Color.White, style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = onDismissError) {
                        Text("V redu", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    // Robber Victim Chooser
    if (robberVictimPrompt != null) {
        AlertDialog(
            onDismissRequest = onDismissRobberPrompt,
            title = { Text("Izberi igralca za krajo karte") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    robberVictimPrompt.victimIds.forEach { vId ->
                        val p = state.players[vId] ?: return@forEach
                        Button(
                            onClick = { onConfirmRobberVictim(vId) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${p.ime} (${p.totalResources()} kart)")
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = onDismissRobberPrompt) {
                    Text("Prekliči")
                }
            }
        )
    }

    // Direct-Play Tablet Local Player Controller Dialog
    if (showFallbackDrawer) {
        LocalPlayerControlDialog(
            state = state,
            initialPlayerId = selectedControlPlayerId,
            onCommand = onHostCommand,
            onDismiss = {
                showFallbackDrawer = false
                selectedControlPlayerId = null
            }
        )
    }

    if (showRulesDialog) {
        RulesDialog(onDismiss = { showRulesDialog = false })
    }

    // Victory Overlay
    if (state.phase == GamePhase.KONEC_IGRE) {
        val winner = state.winnerId?.let { state.players[it] }
        AlertDialog(
            onDismissRequest = {},
            title = {
                Text(
                    text = "Konec igre!",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Zmagovalec je ${winner?.ime ?: "Neznan"} s ${winner?.totalVictoryPoints() ?: 10} točkami zmage!",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    state.turnOrder.mapNotNull { state.players[it] }.forEach { p ->
                        Text("${p.ime}: ${p.totalVictoryPoints()} točk (javne ${p.javneTockeZmage} + skrite ${p.skriteTockeZmage})")
                    }
                }
            },
            confirmButton = {
                Button(onClick = onReturnToLobby) {
                    Text("Nova igra v avli")
                }
            }
        )
    }
}

@Composable
private fun RotatedPlayerCard(
    player: PlayerState,
    isActive: Boolean,
    seat: SeatPosition,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isSide = seat == SeatPosition.LEVO || seat == SeatPosition.DESNO
    val outerW = if (isSide) 82.dp else 245.dp
    val outerH = if (isSide) 245.dp else 72.dp

    Box(
        modifier = modifier.size(outerW, outerH),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .requiredSize(width = 245.dp, height = 72.dp)
                .graphicsLayer { rotationZ = seat.rotationDegrees }
                .border(
                    width = if (isActive) 2.5.dp else 1.dp,
                    color = if (isActive) Color(0xFFFFD54F) else Color.White.copy(alpha = 0.25f),
                    shape = RoundedCornerShape(14.dp)
                )
                .let { mod -> if (onClick != null) mod.clickable(onClick = onClick) else mod },
            colors = CardDefaults.cardColors(
                containerColor = if (isActive) Color(0xFF1E4D6B) else Color(0xFF102A3D)
            ),
            shape = RoundedCornerShape(14.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Color(player.barva.colorHex))
                            .border(1.dp, Color.White, CircleShape)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = player.ime,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        val subtitlePrefix = player.botDifficulty?.let { "Bot ${it.labelSl} • " } ?: ""
                        Text(
                            text = "${subtitlePrefix}Karte: ${player.totalResources()} • Vitez: ${player.odigraniVitezi}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${player.javneTockeZmage} TZ",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    val badges = buildString {
                        if (player.imaNajdaljsoCesto) append("Cesta ")
                        if (player.imaNajvecjoVojsko) append("Vojska")
                    }.trim()
                    if (badges.isNotEmpty()) {
                        Text(
                            text = badges,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF81C784)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimatedDiceOverlay(
    roll: DiceRoll,
    modifier: Modifier = Modifier
) {
    val scale = remember { Animatable(1f) }
    LaunchedEffect(roll.rollSequence) {
        scale.snapTo(1.25f)
        scale.animateTo(1f, animationSpec = tween(350))
    }

    AnimatedContent(
        targetState = roll,
        modifier = modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        },
        label = "dice_overlay"
    ) { r ->
        Surface(
            color = Color(0xE60D1B2A),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.border(1.5.dp, Color(0xFFE6B84C), RoundedCornerShape(14.dp))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DieBox(r.die1)
                DieBox(r.die2)
                Text(
                    text = "= ${r.sum}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (r.sum == 7) Color(0xFFEF5350) else Color(0xFFFFD54F)
                )
            }
        }
    }
}

@Composable
private fun DieBox(value: Int) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFFFDF8EA))
            .border(1.dp, Color(0xFF4E342E), RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = value.toString(),
            color = Color(0xFF1E1E1E),
            fontWeight = FontWeight.ExtraBold,
            style = MaterialTheme.typography.titleMedium
        )
    }
}
