package si.otoknaseljencev.tablet.ui

import androidx.compose.animation.animateColor
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MusicOff
import androidx.compose.material.icons.filled.ScreenRotation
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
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
    isSfxMuted: Boolean,
    isMusicMuted: Boolean,
    onToggleSfx: () -> Unit,
    onToggleMusic: () -> Unit,
    boardRotationMode: BoardRotationMode,
    onToggleBoardRotationMode: () -> Unit,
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

    val density = LocalDensity.current
    val safeInsets = remember(playersBySeat, density) {
        with(density) {
            BoardSafeInsets(
                topPx = if (playersBySeat[SeatPosition.ZGORAJ].orEmpty().isNotEmpty()) 68.dp.toPx() else 12.dp.toPx(),
                bottomPx = if (playersBySeat[SeatPosition.SPODAJ].orEmpty().isNotEmpty()) 68.dp.toPx() else 12.dp.toPx(),
                leftPx = if (playersBySeat[SeatPosition.LEVO].orEmpty().isNotEmpty()) 72.dp.toPx() else 12.dp.toPx(),
                rightPx = if (playersBySeat[SeatPosition.DESNO].orEmpty().isNotEmpty()) 72.dp.toPx() else 12.dp.toPx()
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A2438))
    ) {
        // Full-screen isometric hex board canvas (uses smart safe insets only for occupied edges)
        HexBoardCanvas(
            state = state,
            validTargets = validTargets,
            onVertexTap = onVertexTap,
            onEdgeTap = onEdgeTap,
            onTileTap = onTileTap,
            rotationMode = boardRotationMode,
            safeInsets = safeInsets,
            modifier = Modifier.fillMaxSize()
        )

        // Top Edge (180° rotated)
        val topPlayers = playersBySeat[SeatPosition.ZGORAJ].orEmpty()
        if (topPlayers.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 4.dp, start = 110.dp, end = 110.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                topPlayers.forEach { player ->
                    RotatedPlayerCard(
                        player = player,
                        isActive = player.id == state.activePlayerId,
                        seat = SeatPosition.ZGORAJ,
                        onClick = if (!player.isBot) {
                            { selectedControlPlayerId = player.id; showFallbackDrawer = true }
                        } else null
                    )
                }
            }
        }

        // Bottom Edge (0° upright)
        val bottomPlayers = playersBySeat[SeatPosition.SPODAJ].orEmpty()
        if (bottomPlayers.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 4.dp, start = 110.dp, end = 110.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                bottomPlayers.forEach { player ->
                    RotatedPlayerCard(
                        player = player,
                        isActive = player.id == state.activePlayerId,
                        seat = SeatPosition.SPODAJ,
                        onClick = if (!player.isBot) {
                            { selectedControlPlayerId = player.id; showFallbackDrawer = true }
                        } else null
                    )
                }
            }
        }

        // Left Edge (90° rotated)
        val leftPlayers = playersBySeat[SeatPosition.LEVO].orEmpty()
        if (leftPlayers.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                leftPlayers.forEach { player ->
                    RotatedPlayerCard(
                        player = player,
                        isActive = player.id == state.activePlayerId,
                        seat = SeatPosition.LEVO,
                        onClick = if (!player.isBot) {
                            { selectedControlPlayerId = player.id; showFallbackDrawer = true }
                        } else null
                    )
                }
            }
        }

        // Right Edge (270° rotated)
        val rightPlayers = playersBySeat[SeatPosition.DESNO].orEmpty()
        if (rightPlayers.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                rightPlayers.forEach { player ->
                    RotatedPlayerCard(
                        player = player,
                        isActive = player.id == state.activePlayerId,
                        seat = SeatPosition.DESNO,
                        onClick = if (!player.isBot) {
                            { selectedControlPlayerId = player.id; showFallbackDrawer = true }
                        } else null
                    )
                }
            }
        }

        // Animated Dice top-right below host controls and clear of right seat card
        state.lastDiceRoll?.let { roll ->
            AnimatedDiceOverlay(
                roll = roll,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 82.dp, end = 84.dp)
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
                    .padding(start = 82.dp, bottom = 12.dp)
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
                        .padding(start = 82.dp, bottom = 12.dp)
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

        // Top-Left Fading History Terminal
        ActionHistoryTerminal(
            phase = state.phase,
            actionLog = state.actionLog,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 10.dp, top = 8.dp)
        )

        // Top-Right Host Action Cluster (2 compact rows, never overlaps top player)
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 10.dp, top = 8.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(
                    onClick = {
                        selectedControlPlayerId = null
                        showFallbackDrawer = true
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(34.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    )
                ) {
                    Text("Igraj na tablici", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onUndo,
                    enabled = undoCount > 0,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(34.dp),
                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 0.dp)
                ) {
                    Text("Razveljavi ($undoCount)", fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = onReturnToLobby,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(34.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                ) {
                    Text("Avla", fontSize = 12.sp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                val activeAudioColor = MaterialTheme.colorScheme.onSurface
                val mutedAudioColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                OutlinedButton(
                    onClick = onToggleBoardRotationMode,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(32.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.ScreenRotation,
                        contentDescription = "Način obračanja plošče",
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(boardRotationMode.shortLabelSl, fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = onToggleSfx,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(32.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = if (isSfxMuted) mutedAudioColor else activeAudioColor
                    )
                ) {
                    Icon(
                        imageVector = if (isSfxMuted) {
                            Icons.AutoMirrored.Filled.VolumeOff
                        } else {
                            Icons.AutoMirrored.Filled.VolumeUp
                        },
                        contentDescription = if (isSfxMuted) "Vklopi SFX" else "Izklopi SFX",
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(3.dp))
                    Text("SFX", fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = onToggleMusic,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(32.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = if (isMusicMuted) mutedAudioColor else activeAudioColor
                    )
                ) {
                    Icon(
                        imageVector = if (isMusicMuted) {
                            Icons.Filled.MusicOff
                        } else {
                            Icons.Filled.MusicNote
                        },
                        contentDescription = if (isMusicMuted) "Vklopi glasbo" else "Izklopi glasbo",
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(3.dp))
                    Text("Glasba", fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = { showRulesDialog = true },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(32.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Text("Navodila", fontSize = 11.sp)
                }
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
private fun ActionHistoryTerminal(
    phase: GamePhase,
    actionLog: List<String>,
    modifier: Modifier = Modifier
) {
    var idleDimmed by remember { mutableStateOf(false) }
    LaunchedEffect(actionLog.size, actionLog.lastOrNull()) {
        idleDimmed = false
        delay(8000L)
        idleDimmed = true
    }
    val overallAlpha by animateFloatAsState(
        targetValue = if (idleDimmed) 0.62f else 0.96f,
        animationSpec = tween(1800),
        label = "terminal_idle_fade"
    )

    val recentLogs = remember(actionLog) { actionLog.takeLast(7).reversed() }
    val rowAlphas = listOf(0.95f, 0.72f, 0.52f, 0.36f, 0.24f, 0.14f, 0.08f)

    Box(
        modifier = modifier
            .widthIn(min = 210.dp, max = 268.dp)
            .graphicsLayer { alpha = overallAlpha }
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xB806131E),
                        Color(0x6606131E),
                        Color(0x0006131E)
                    )
                )
            )
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = "> ${phase.labelSl}",
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            recentLogs.forEachIndexed { idx, line ->
                val lineAlpha = rowAlphas.getOrElse(idx) { 0.06f }
                Text(
                    text = if (idx == 0) "› $line" else "  $line",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp,
                    lineHeight = 13.sp,
                    color = Color(0xFFD6E4F0).copy(alpha = lineAlpha),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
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
    val outerW = if (isSide) 66.dp else 236.dp
    val outerH = if (isSide) 236.dp else 62.dp

    val borderColor = if (isActive) {
        val pulseTransition = rememberInfiniteTransition(label = "active_player_border")
        val animated by pulseTransition.animateColor(
            initialValue = Color(0xFFFFD600),
            targetValue = Color(0xFF00E676),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "yellow_green_pulse"
        )
        animated
    } else {
        Color.White.copy(alpha = 0.25f)
    }

    Box(
        modifier = modifier.size(outerW, outerH),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .requiredSize(width = 236.dp, height = 62.dp)
                .graphicsLayer { rotationZ = seat.rotationDegrees }
                .border(
                    width = if (isActive) 4.5.dp else 1.dp,
                    color = borderColor,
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
                    .padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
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
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val subtitlePrefix = player.botDifficulty?.let { "Bot ${it.labelSl} • " } ?: ""
                        Text(
                            text = "${subtitlePrefix}Karte: ${player.totalResources()} • Vitez: ${player.odigraniVitezi}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${player.javneTockeZmage} TZ",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false
                    )
                    val badges = buildString {
                        if (player.imaNajdaljsoCesto) append("Cesta ")
                        if (player.imaNajvecjoVojsko) append("Vojska")
                    }.trim()
                    if (badges.isNotEmpty()) {
                        Text(
                            text = badges,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF81C784),
                            maxLines = 1,
                            softWrap = false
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
    val rotation = remember { Animatable(0f) }
    var displayedDie1 by remember(roll.rollSequence) { mutableIntStateOf(roll.die1) }
    var displayedDie2 by remember(roll.rollSequence) { mutableIntStateOf(roll.die2) }
    var isRolling by remember(roll.rollSequence) { mutableStateOf(true) }

    LaunchedEffect(roll.rollSequence) {
        isRolling = true
        scale.snapTo(1.32f)
        rotation.snapTo(-18f)

        val stepDelays = longArrayOf(65L, 70L, 80L, 95L, 110L, 125L, 145L, 165L)
        val rotTargets = floatArrayOf(15f, -13f, 11f, -8f, 6f, -4f, 2f, 0f)
        val scaleTargets = floatArrayOf(1.18f, 1.06f, 1.15f, 1.02f, 1.10f, 0.96f, 1.04f, 1.0f)

        for (i in stepDelays.indices) {
            displayedDie1 = ((roll.die1 + i * 2) % 6) + 1
            displayedDie2 = ((roll.die2 + i * 3 + 1) % 6) + 1
            rotation.animateTo(rotTargets[i], animationSpec = tween(stepDelays[i].toInt()))
            scale.animateTo(scaleTargets[i], animationSpec = tween(stepDelays[i].toInt()))
        }

        displayedDie1 = roll.die1
        displayedDie2 = roll.die2
        isRolling = false
        scale.snapTo(1.18f)
        scale.animateTo(1f, animationSpec = tween(220))
    }

    Surface(
        color = Color(0xE60D1B2A),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .border(2.dp, Color(0xFFE6B84C), RoundedCornerShape(16.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DieBox(displayedDie1, rotationDeg = rotation.value)
            DieBox(displayedDie2, rotationDeg = -rotation.value * 0.85f)
            Text(
                text = if (isRolling) "…" else "= ${roll.sum}",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                color = if (!isRolling && roll.sum == 7) Color(0xFFEF5350) else Color(0xFFFFD54F)
            )
        }
    }
}

@Composable
private fun DieBox(value: Int, rotationDeg: Float = 0f) {
    Box(
        modifier = Modifier
            .size(52.dp)
            .graphicsLayer { rotationZ = rotationDeg }
            .clip(RoundedCornerShape(11.dp))
            .background(Color(0xFFFDF8EA))
            .border(2.dp, Color(0xFF4E342E), RoundedCornerShape(11.dp)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(8.dp)) {
            val pipRadius = size.minDimension * 0.115f
            val left = size.width * 0.20f
            val cx = size.width * 0.50f
            val right = size.width * 0.80f
            val top = size.height * 0.20f
            val cy = size.height * 0.50f
            val bottom = size.height * 0.80f
            val pipColor = Color(0xFF1E1E1E)

            val coords = when (value) {
                1 -> listOf(Offset(cx, cy))
                2 -> listOf(Offset(left, top), Offset(right, bottom))
                3 -> listOf(Offset(left, top), Offset(cx, cy), Offset(right, bottom))
                4 -> listOf(Offset(left, top), Offset(right, top), Offset(left, bottom), Offset(right, bottom))
                5 -> listOf(Offset(left, top), Offset(right, top), Offset(cx, cy), Offset(left, bottom), Offset(right, bottom))
                else -> listOf(
                    Offset(left, top), Offset(right, top),
                    Offset(left, cy), Offset(right, cy),
                    Offset(left, bottom), Offset(right, bottom)
                )
            }
            for (pt in coords) {
                drawCircle(color = pipColor, radius = pipRadius, center = pt)
            }
        }
    }
}
