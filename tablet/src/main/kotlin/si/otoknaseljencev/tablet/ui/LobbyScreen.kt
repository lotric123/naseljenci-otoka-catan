package si.otoknaseljencev.tablet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MusicOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import si.otoknaseljencev.shared.model.BotDifficulty
import si.otoknaseljencev.shared.model.GameState
import si.otoknaseljencev.shared.model.PlayerColor
import si.otoknaseljencev.shared.model.SeatPosition

@Composable
fun LobbyScreen(
    state: GameState,
    localIp: String,
    port: Int,
    nsdStatus: String,
    qrBitmap: Bitmap,
    hasSavedGame: Boolean,
    isSfxMuted: Boolean,
    isMusicMuted: Boolean,
    onToggleSfx: () -> Unit,
    onToggleMusic: () -> Unit,
    onChangeSeat: (String, SeatPosition) -> Unit,
    onChangeColor: (String, PlayerColor) -> Unit,
    onAddLocalPlayer: (String, PlayerColor) -> Unit,
    onAddBotPlayer: (BotDifficulty, PlayerColor, String?) -> Unit,
    onRemovePlayer: (String) -> Unit,
    onStartGame: () -> Unit,
    onResumeSavedGame: () -> Unit
) {
    var showAddPlayerDialog by remember { mutableStateOf(false) }
    var showAddBotDialog by remember { mutableStateOf(false) }
    var showRulesDialog by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        // Left Pane: Connection Info + QR Code
        Card(
            modifier = Modifier
                .weight(0.42f)
                .fillMaxHeight(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Otok Naseljencev",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Digitalna igralna plošča za mizo",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Box(
                    modifier = Modifier
                        .size(210.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White)
                        .padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "QR koda za povezavo",
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "http://$localIp:$port",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = nsdStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = "Skeniraj QR kodo s telefonom (iOS ali Android) ali odpri zgornji naslov v brskalniku – brez nameščanja aplikacije.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val activeAudioColor = MaterialTheme.colorScheme.onSurface
                    val mutedAudioColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                    OutlinedButton(
                        onClick = onToggleSfx,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(34.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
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
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text("SFX", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = onToggleMusic,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(34.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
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
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text("Glasba", fontSize = 12.sp)
                    }
                }

                if (hasSavedGame) {
                    OutlinedButton(
                        onClick = onResumeSavedGame,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Nadaljuj shranjeno igro")
                    }
                }
            }
        }

        // Right Pane: Players & Seating
        Card(
            modifier = Modifier
                .weight(0.58f)
                .fillMaxHeight(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Povezani igralci (${state.players.size}/4)",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Določi pozicijo sedenja ob robu mize za vsakega igralca.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { showRulesDialog = true }) {
                            Text("Navodila")
                        }
                        if (state.players.size < 4) {
                            OutlinedButton(onClick = { showAddBotDialog = true }) {
                                Text("+ Bot")
                            }
                            OutlinedButton(onClick = { showAddPlayerDialog = true }) {
                                Text("+ Lokalni igralec")
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                if (state.players.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Čakam na telefone igralcev…",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val orderedPlayers = state.turnOrder.mapNotNull { state.players[it] }
                        items(orderedPlayers, key = { it.id }) { player ->
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                                ),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(
                                                modifier = Modifier
                                                    .size(20.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(player.barva.colorHex))
                                                    .border(1.5.dp, Color.White, CircleShape)
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Text(
                                                text = player.ime,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            val statusLabel = when {
                                                player.botDifficulty != null -> "• Bot (${player.botDifficulty!!.labelSl})"
                                                player.povezan -> "• Povezan"
                                                else -> "• Lokalen / Brez povezave"
                                            }
                                            val statusColor = when {
                                                player.botDifficulty != null -> MaterialTheme.colorScheme.secondary
                                                player.povezan -> Color(0xFF81C784)
                                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                            Text(
                                                text = statusLabel,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = statusColor
                                            )
                                        }

                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            PlayerColor.entries.forEach { c ->
                                                val selected = c == player.barva
                                                Box(
                                                    modifier = Modifier
                                                        .size(if (selected) 26.dp else 20.dp)
                                                        .clip(CircleShape)
                                                        .background(Color(c.colorHex))
                                                        .border(
                                                            width = if (selected) 2.5.dp else 1.dp,
                                                            color = if (selected) Color.White else Color.Black.copy(alpha = 0.4f),
                                                            shape = CircleShape
                                                        )
                                                        .clickable { onChangeColor(player.id, c) }
                                                )
                                            }
                                            TextButton(onClick = { onRemovePlayer(player.id) }) {
                                                Text("✕", color = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Sedenje:",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        SeatPosition.entries.forEach { seat ->
                                            FilterChip(
                                                selected = player.smerSedenja == seat,
                                                onClick = { onChangeSeat(player.id, seat) },
                                                label = { Text(seat.labelSl) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                Button(
                    onClick = onStartGame,
                    enabled = state.players.size >= 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(
                        text = if (state.players.size < 2) {
                            "Za začetek sta potrebna vsaj 2 igralca"
                        } else {
                            "Začni igro (${state.players.size} igralci)"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    if (showAddPlayerDialog) {
        var name by remember { mutableStateOf("Igralec ${state.players.size + 1}") }
        var color by remember {
            val used = state.players.values.map { it.barva }.toSet()
            mutableStateOf(PlayerColor.entries.firstOrNull { it !in used } ?: PlayerColor.RDECA)
        }
        AlertDialog(
            onDismissRequest = { showAddPlayerDialog = false },
            title = { Text("Dodaj lokalnega igralca") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Ime igralca") },
                        singleLine = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlayerColor.entries.forEach { c ->
                            FilterChip(
                                selected = color == c,
                                onClick = { color = c },
                                label = { Text(c.labelSl) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onAddLocalPlayer(name, color)
                    showAddPlayerDialog = false
                }) {
                    Text("Dodaj")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddPlayerDialog = false }) {
                    Text("Prekliči")
                }
            }
        )
    }

    if (showAddBotDialog) {
        var difficulty by remember { mutableStateOf(BotDifficulty.SREDNJA) }
        var botName by remember { mutableStateOf("") }
        var botColor by remember {
            val used = state.players.values.map { it.barva }.toSet()
            mutableStateOf(PlayerColor.entries.firstOrNull { it !in used } ?: PlayerColor.RDECA)
        }
        AlertDialog(
            onDismissRequest = { showAddBotDialog = false },
            title = { Text("Dodaj bota") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Težavnost bota:", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BotDifficulty.entries.forEach { diff ->
                            FilterChip(
                                selected = difficulty == diff,
                                onClick = { difficulty = diff },
                                label = { Text(diff.labelSl) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = botName,
                        onValueChange = { botName = it },
                        label = { Text("Ime bota (neobvezno)") },
                        singleLine = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlayerColor.entries.forEach { c ->
                            FilterChip(
                                selected = botColor == c,
                                onClick = { botColor = c },
                                label = { Text(c.labelSl) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onAddBotPlayer(difficulty, botColor, botName.ifBlank { null })
                    showAddBotDialog = false
                }) {
                    Text("Dodaj bota")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddBotDialog = false }) {
                    Text("Prekliči")
                }
            }
        )
    }

    if (showRulesDialog) {
        RulesDialog(onDismiss = { showRulesDialog = false })
    }
}
