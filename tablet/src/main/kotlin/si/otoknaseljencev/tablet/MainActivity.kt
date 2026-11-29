package si.otoknaseljencev.tablet

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import si.otoknaseljencev.shared.model.GamePhase
import si.otoknaseljencev.tablet.ui.BoardScreen
import si.otoknaseljencev.tablet.ui.LobbyScreen
import si.otoknaseljencev.tablet.ui.TabletViewModel
import si.otoknaseljencev.tablet.ui.theme.TabletTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            TabletTheme {
                val vm: TabletViewModel = viewModel()
                val state by vm.gameState.collectAsState()
                val nsdStatus by vm.nsdStatus.collectAsState()
                val undoCount by vm.undoCount.collectAsState()
                val hasSavedGame by vm.hasSavedGame.collectAsState()
                val hostError by vm.hostError.collectAsState()
                val robberPrompt by vm.robberVictimPrompt.collectAsState()
                val isSfxMuted by vm.isSfxMuted.collectAsState()
                val isMusicMuted by vm.isMusicMuted.collectAsState()
                val boardRotationMode by vm.boardRotationMode.collectAsState()
                val lifecycleOwner = LocalLifecycleOwner.current

                DisposableEffect(lifecycleOwner, vm) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_RESUME -> vm.onAppForegrounded()
                            Lifecycle.Event.ON_PAUSE -> vm.onAppBackgrounded()
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                if (state.phase == GamePhase.LOBBY) {
                    LobbyScreen(
                        state = state,
                        localIp = vm.localIpAddress,
                        port = vm.serverPort,
                        nsdStatus = nsdStatus,
                        qrBitmap = vm.qrBitmap,
                        hasSavedGame = hasSavedGame,
                        isSfxMuted = isSfxMuted,
                        isMusicMuted = isMusicMuted,
                        onToggleSfx = vm::toggleSfxMute,
                        onToggleMusic = vm::toggleMusicMute,
                        onChangeSeat = vm::changePlayerSeat,
                        onChangeColor = vm::changePlayerColor,
                        onAddLocalPlayer = vm::addLocalPlayer,
                        onAddBotPlayer = vm::addBotPlayer,
                        onRemovePlayer = vm::removeLobbyPlayer,
                        onStartGame = vm::startGame,
                        onResumeSavedGame = vm::resumeSavedGame
                    )
                } else {
                    BoardScreen(
                        state = state,
                        validTargets = vm.validTargetsForCurrentState(),
                        undoCount = undoCount,
                        hostError = hostError,
                        robberVictimPrompt = robberPrompt,
                        onVertexTap = vm::onBoardVertexTap,
                        onEdgeTap = vm::onBoardEdgeTap,
                        onTileTap = vm::onBoardTileTap,
                        onConfirmRobberVictim = vm::confirmRobberVictim,
                        onDismissRobberPrompt = vm::dismissRobberPrompt,
                        onUndo = vm::undoLastMove,
                        isSfxMuted = isSfxMuted,
                        isMusicMuted = isMusicMuted,
                        onToggleSfx = vm::toggleSfxMute,
                        onToggleMusic = vm::toggleMusicMute,
                        boardRotationMode = boardRotationMode,
                        onToggleBoardRotationMode = vm::toggleBoardRotationMode,
                        onHostCommand = vm::applyHostCommand,
                        onReturnToLobby = vm::returnToLobby,
                        onDismissError = vm::clearHostError
                    )
                }
            }
        }
    }
}
