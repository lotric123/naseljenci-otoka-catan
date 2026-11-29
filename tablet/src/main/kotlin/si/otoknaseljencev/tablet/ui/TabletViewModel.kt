package si.otoknaseljencev.tablet.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import si.otoknaseljencev.shared.engine.BotEngine
import si.otoknaseljencev.shared.engine.EngineResult
import si.otoknaseljencev.shared.engine.GameEngine
import si.otoknaseljencev.shared.model.BotDifficulty
import si.otoknaseljencev.shared.model.BuildIntent
import si.otoknaseljencev.shared.model.DevCardType
import si.otoknaseljencev.shared.model.GamePhase
import si.otoknaseljencev.shared.model.GameState
import si.otoknaseljencev.shared.model.HexCoord
import si.otoknaseljencev.shared.model.PlayerColor
import si.otoknaseljencev.shared.model.ResourceType
import si.otoknaseljencev.shared.model.SeatPosition
import si.otoknaseljencev.shared.protocol.ClientCommand
import si.otoknaseljencev.shared.protocol.DevCardParams
import si.otoknaseljencev.shared.protocol.ServerMessage
import si.otoknaseljencev.shared.protocol.StateProjector
import si.otoknaseljencev.shared.protocol.ValidBuildTargets
import si.otoknaseljencev.tablet.audio.BackgroundMusicManager
import si.otoknaseljencev.tablet.audio.SoundEffect
import si.otoknaseljencev.tablet.audio.TableSoundManager
import si.otoknaseljencev.tablet.network.GameWebSocketServer
import si.otoknaseljencev.tablet.network.NetworkUtils
import si.otoknaseljencev.tablet.network.NsdAdvertiser
import si.otoknaseljencev.tablet.storage.GameStateStorage

data class RobberVictimPrompt(
    val targetTile: HexCoord,
    val victimIds: List<String>
)

class TabletViewModel(application: Application) : AndroidViewModel(application) {

    private val storage = GameStateStorage(application)
    private val nsdAdvertiser = NsdAdvertiser(application)
    private val soundManager = TableSoundManager(application, viewModelScope)
    private val musicManager = BackgroundMusicManager(application, viewModelScope)
    private val stateMutex = Mutex()

    val isSfxMuted: StateFlow<Boolean> = soundManager.isMuted
    val isMusicMuted: StateFlow<Boolean> = musicManager.isMuted

    private val uiPrefs = application.getSharedPreferences("otok_naseljencev_ui", Context.MODE_PRIVATE)
    private val _boardRotationMode = MutableStateFlow(
        runCatching {
            BoardRotationMode.valueOf(
                uiPrefs.getString("board_rotation_mode", BoardRotationMode.FOLLOW_PLAYER.name)
                    ?: BoardRotationMode.FOLLOW_PLAYER.name
            )
        }.getOrDefault(BoardRotationMode.FOLLOW_PLAYER)
    )
    val boardRotationMode: StateFlow<BoardRotationMode> = _boardRotationMode.asStateFlow()

    private val _gameState = MutableStateFlow(GameEngine.createLobbyState())
    val gameState: StateFlow<GameState> = _gameState.asStateFlow()

    private val _undoCount = MutableStateFlow(0)
    val undoCount: StateFlow<Int> = _undoCount.asStateFlow()

    private val _hasSavedGame = MutableStateFlow(storage.hasSavedGame())
    val hasSavedGame: StateFlow<Boolean> = _hasSavedGame.asStateFlow()

    private val _hostError = MutableStateFlow<String?>(null)
    val hostError: StateFlow<String?> = _hostError.asStateFlow()

    private val _robberVictimPrompt = MutableStateFlow<RobberVictimPrompt?>(null)
    val robberVictimPrompt: StateFlow<RobberVictimPrompt?> = _robberVictimPrompt.asStateFlow()

    val nsdStatus: StateFlow<String> = nsdAdvertiser.status

    val localIpAddress: String = NetworkUtils.getLocalIpv4Address()
    val serverPort: Int = GameWebSocketServer.DEFAULT_PORT
    val qrBitmap: Bitmap = NetworkUtils.generateQrBitmap("http://$localIpAddress:$serverPort/")

    private val undoStack = ArrayDeque<GameState>()
    private val maxUndoDepth = 50
    private var botJob: Job? = null

    private val wsServer = GameWebSocketServer(
        context = application,
        scope = viewModelScope,
        onJoinRequest = { joinCmd, reply ->
            handleJoin(joinCmd, reply)
        },
        onCommand = { playerId, command, replyError ->
            handleClientCommand(playerId, command, replyError)
        },
        onDisconnect = { playerId ->
            stateMutex.withLock {
                val updated = GameEngine.markPlayerDisconnected(_gameState.value, playerId)
                commitState(updated, pushUndo = false, persist = updated.phase != GamePhase.LOBBY)
            }
        }
    )

    init {
        wsServer.start(serverPort)
        nsdAdvertiser.start(serverPort)
    }

    private suspend fun handleJoin(
        cmd: ClientCommand.JoinGame,
        reply: suspend (ServerMessage) -> Unit
    ): String? {
        return stateMutex.withLock {
            val res = GameEngine.addOrUpdatePlayer(
                state = _gameState.value,
                playerName = cmd.playerName,
                preferredColor = cmd.preferredColor,
                existingPlayerId = cmd.playerId
            )
            if (res == null) {
                val reason = if (_gameState.value.phase != GamePhase.LOBBY) {
                    "Igra je že v teku (za ponovno povezavo uporabi isto ime)."
                } else {
                    "Igralnica je polna (največ 4 igralci)."
                }
                reply(ServerMessage.ActionError(reason))
                return@withLock null
            }
            val (nextState, assignedId) = res
            val player = nextState.players.getValue(assignedId)
            reply(
                ServerMessage.JoinAccepted(
                    playerId = assignedId,
                    playerName = player.ime,
                    color = player.barva
                )
            )
            commitState(nextState, pushUndo = false, persist = nextState.phase != GamePhase.LOBBY)
            reply(StateProjector.toPublicUpdate(nextState))
            StateProjector.toPrivateHand(nextState, assignedId)?.let { reply(it) }
            assignedId
        }
    }

    private suspend fun handleClientCommand(
        playerId: String,
        command: ClientCommand,
        replyError: suspend (String) -> Unit
    ) {
        stateMutex.withLock {
            val current = _gameState.value
            val result = GameEngine.applyCommand(current, command)
            when (result) {
                is EngineResult.Failure -> replyError(result.reasonSl)
                is EngineResult.Success -> {
                    val isDiceRoll = command is ClientCommand.RollDice
                    val pushUndo = command !is ClientCommand.SelectBuildIntent && !isDiceRoll
                    commitState(result.state, pushUndo = pushUndo, persist = true, clearUndo = isDiceRoll)
                    playSoundsForTransition(current, command, result.state)
                }
            }
        }
    }

    private suspend fun commitState(
        nextState: GameState,
        pushUndo: Boolean,
        persist: Boolean,
        clearUndo: Boolean = false,
        botDelayMs: Long = 650L
    ) {
        if (clearUndo) {
            undoStack.clear()
            _undoCount.value = 0
        } else if (pushUndo) {
            if (undoStack.size >= maxUndoDepth) {
                undoStack.removeFirst()
            }
            undoStack.addLast(_gameState.value)
            _undoCount.value = undoStack.size
        }
        _gameState.value = nextState
        if (persist && nextState.phase != GamePhase.LOBBY) {
            storage.save(nextState)
            _hasSavedGame.value = true
        }
        wsServer.broadcastState(nextState)
        scheduleBotStepIfNeeded(nextState, botDelayMs)
    }

    private fun scheduleBotStepIfNeeded(state: GameState, delayMs: Long) {
        botJob?.cancel()
        if (state.phase == GamePhase.LOBBY || state.phase == GamePhase.KONEC_IGRE) return

        val actingBotId = findActingBotId(state) ?: return
        botJob = viewModelScope.launch {
            delay(delayMs)
            stateMutex.withLock {
                val current = _gameState.value
                if (current.phase == GamePhase.LOBBY || current.phase == GamePhase.KONEC_IGRE) return@withLock
                val botId = findActingBotId(current) ?: return@withLock
                if (botId != actingBotId && current.players[botId]?.isBot != true) return@withLock
                val cmd = BotEngine.decideNextCommand(current, botId) ?: return@withLock
                when (val res = GameEngine.applyCommand(current, cmd)) {
                    is EngineResult.Success -> {
                        val isDiceRoll = cmd is ClientCommand.RollDice
                        val nextDelay = if (isDiceRoll) 1650L else 650L
                        commitState(
                            res.state,
                            pushUndo = !isDiceRoll,
                            persist = true,
                            clearUndo = isDiceRoll,
                            botDelayMs = nextDelay
                        )
                        playSoundsForTransition(current, cmd, res.state)
                    }
                    is EngineResult.Failure -> Unit
                }
            }
        }
    }

    private fun findActingBotId(state: GameState): String? {
        if (state.phase == GamePhase.CAKANJE_NA_ODLAGANJE) {
            return state.pendingDiscardPlayerIds.firstOrNull { state.players[it]?.isBot == true }
        }
        val trade = state.activeTradeOffer
        if (trade != null) {
            val botResponder = state.turnOrder.firstOrNull { id ->
                state.players[id]?.isBot == true &&
                    id != trade.fromPlayerId &&
                    id !in trade.declinedByPlayerIds
            }
            if (botResponder != null) return botResponder
        }
        return state.activePlayer?.takeIf { it.isBot }?.id
    }

    fun validTargetsForCurrentState(): ValidBuildTargets =
        StateProjector.computeValidTargets(_gameState.value)

    fun changePlayerSeat(playerId: String, seat: SeatPosition) {
        viewModelScope.launch {
            stateMutex.withLock {
                val next = GameEngine.updatePlayerSeat(_gameState.value, playerId, seat)
                commitState(next, pushUndo = false, persist = next.phase != GamePhase.LOBBY)
            }
        }
    }

    fun changePlayerColor(playerId: String, color: PlayerColor) {
        viewModelScope.launch {
            stateMutex.withLock {
                val next = GameEngine.updatePlayerColor(_gameState.value, playerId, color)
                commitState(next, pushUndo = false, persist = false)
            }
        }
    }

    fun addLocalPlayer(name: String, color: PlayerColor) {
        viewModelScope.launch {
            stateMutex.withLock {
                val res = GameEngine.addOrUpdatePlayer(_gameState.value, name, color)
                if (res == null) {
                    _hostError.value = "Največje število igralcev (4) je doseženo."
                } else {
                    commitState(res.first, pushUndo = false, persist = false)
                }
            }
        }
    }

    fun addBotPlayer(difficulty: BotDifficulty, color: PlayerColor, customName: String?) {
        viewModelScope.launch {
            stateMutex.withLock {
                val res = GameEngine.addBotPlayer(_gameState.value, difficulty, color, customName)
                if (res == null) {
                    _hostError.value = "Največje število igralcev (4) je doseženo."
                } else {
                    commitState(res.first, pushUndo = false, persist = false)
                }
            }
        }
    }

    fun removeLobbyPlayer(playerId: String) {
        viewModelScope.launch {
            stateMutex.withLock {
                val next = GameEngine.removePlayer(_gameState.value, playerId)
                commitState(next, pushUndo = false, persist = false)
            }
        }
    }

    fun startGame() {
        viewModelScope.launch {
            stateMutex.withLock {
                when (val res = GameEngine.startGame(_gameState.value)) {
                    is EngineResult.Failure -> _hostError.value = res.reasonSl
                    is EngineResult.Success -> {
                        undoStack.clear()
                        _undoCount.value = 0
                        commitState(res.state, pushUndo = false, persist = true)
                        soundManager.play(SoundEffect.TURN_START)
                    }
                }
            }
        }
    }

    fun resumeSavedGame() {
        viewModelScope.launch {
            stateMutex.withLock {
                val loaded = storage.load()
                if (loaded == null) {
                    _hostError.value = "Shranjena igra ni na voljo."
                    _hasSavedGame.value = false
                    return@withLock
                }
                val disconnectedPlayers = loaded.players.mapValues { (_, p) ->
                    p.copy(povezan = p.isBot)
                }
                undoStack.clear()
                _undoCount.value = 0
                commitState(loaded.copy(players = disconnectedPlayers), pushUndo = false, persist = true, botDelayMs = 900L)
            }
        }
    }

    fun undoLastMove() {
        viewModelScope.launch {
            stateMutex.withLock {
                val previous = undoStack.removeLastOrNull() ?: return@withLock
                _undoCount.value = undoStack.size
                _robberVictimPrompt.value = null
                commitState(previous, pushUndo = false, persist = previous.phase != GamePhase.LOBBY, botDelayMs = 1500L)
                soundManager.play(SoundEffect.UI_CLICK)
            }
        }
    }

    fun returnToLobby() {
        viewModelScope.launch {
            stateMutex.withLock {
                botJob?.cancel()
                undoStack.clear()
                _undoCount.value = 0
                _robberVictimPrompt.value = null
                storage.clear()
                _hasSavedGame.value = false
                commitState(GameEngine.createLobbyState(), pushUndo = false, persist = false)
            }
        }
    }

    fun clearHostError() {
        _hostError.value = null
    }

    fun dismissRobberPrompt() {
        _robberVictimPrompt.value = null
    }

    fun onBoardVertexTap(vertexId: Int) {
        val state = _gameState.value
        val activeId = state.activePlayerId ?: return
        val cmd = when {
            state.phase == GamePhase.ZACETNA_POSTAVITEV_NASELJA ->
                ClientCommand.BuildSettlement(activeId, vertexId)
            state.phase == GamePhase.GLAVNA_FAZA && state.activeBuildIntent == BuildIntent.SETTLEMENT ->
                ClientCommand.BuildSettlement(activeId, vertexId)
            state.phase == GamePhase.GLAVNA_FAZA && state.activeBuildIntent == BuildIntent.CITY ->
                ClientCommand.UpgradeToCity(activeId, vertexId)
            else -> return
        }
        applyHostCommand(cmd)
    }

    fun onBoardEdgeTap(edgeId: Int) {
        val state = _gameState.value
        val activeId = state.activePlayerId ?: return
        val canPlaceRoad = state.phase == GamePhase.ZACETNA_POSTAVITEV_CESTE ||
            state.phase == GamePhase.GRADNJA_CEST_KARTA ||
            (state.phase == GamePhase.GLAVNA_FAZA && state.activeBuildIntent == BuildIntent.ROAD)
        if (!canPlaceRoad) return
        applyHostCommand(ClientCommand.BuildRoad(activeId, edgeId))
    }

    fun onBoardTileTap(tileCoord: HexCoord) {
        val state = _gameState.value
        val activeId = state.activePlayerId ?: return
        if (state.phase != GamePhase.PREMIK_ROPARJA) return
        if (tileCoord == state.robber.tileCoord) return

        val victims = GameEngine.getRobberVictims(state, tileCoord, activeId)
        if (victims.size > 1) {
            _robberVictimPrompt.value = RobberVictimPrompt(tileCoord, victims)
        } else {
            applyHostCommand(ClientCommand.MoveRobber(activeId, tileCoord, victims.firstOrNull()))
        }
    }

    fun confirmRobberVictim(victimId: String) {
        val prompt = _robberVictimPrompt.value ?: return
        val activeId = _gameState.value.activePlayerId ?: return
        _robberVictimPrompt.value = null
        applyHostCommand(ClientCommand.MoveRobber(activeId, prompt.targetTile, victimId))
    }

    fun toggleSfxMute() {
        soundManager.toggleMute()
    }

    fun toggleMusicMute() {
        musicManager.toggleMute()
    }

    fun toggleBoardRotationMode() {
        val next = _boardRotationMode.value.next()
        _boardRotationMode.value = next
        uiPrefs.edit().putString("board_rotation_mode", next.name).apply()
    }

    fun onAppForegrounded() {
        musicManager.onForeground()
    }

    fun onAppBackgrounded() {
        musicManager.onBackground()
    }

    fun applyHostCommand(command: ClientCommand) {
        viewModelScope.launch {
            stateMutex.withLock {
                val prev = _gameState.value
                val res = GameEngine.applyCommand(prev, command)
                when (res) {
                    is EngineResult.Failure -> {
                        _hostError.value = res.reasonSl
                        soundManager.play(SoundEffect.ERROR)
                    }
                    is EngineResult.Success -> {
                        val isDiceRoll = command is ClientCommand.RollDice
                        val pushUndo = command !is ClientCommand.SelectBuildIntent && !isDiceRoll
                        commitState(res.state, pushUndo = pushUndo, persist = true, clearUndo = isDiceRoll)
                        playSoundsForTransition(prev, command, res.state)
                    }
                }
            }
        }
    }

    private fun playSoundsForTransition(
        prevState: GameState,
        command: ClientCommand,
        nextState: GameState
    ) {
        val gainedResources = ResourceType.entries.filter { res ->
            val prevSum = prevState.players.values.sumOf { it.resourceCount(res) }
            val nextSum = nextState.players.values.sumOf { it.resourceCount(res) }
            nextSum > prevSum
        }

        val claimedSpecialAward = nextState.players.any { (id, nextP) ->
            val prevP = prevState.players[id] ?: return@any false
            (!prevP.imaNajdaljsoCesto && nextP.imaNajdaljsoCesto) ||
                (!prevP.imaNajvecjoVojsko && nextP.imaNajvecjoVojsko)
        }
        val justWon = prevState.phase != GamePhase.KONEC_IGRE && nextState.phase == GamePhase.KONEC_IGRE

        val sequence = buildList {
            when (command) {
                is ClientCommand.RollDice -> {
                    add(0L to SoundEffect.DICE_ROLL)
                    if (nextState.lastDiceRoll?.sum == 7) {
                        add(850L to SoundEffect.ROBBER_SEVEN)
                    } else {
                        gainedResources.forEachIndexed { idx, res ->
                            add((850L + idx * 480L) to SoundEffect.forResource(res))
                        }
                    }
                }
                is ClientCommand.BuildRoad -> add(0L to SoundEffect.BUILD_ROAD)
                is ClientCommand.BuildSettlement -> {
                    add(0L to SoundEffect.BUILD_SETTLEMENT)
                    if (gainedResources.isNotEmpty()) {
                        add(650L to SoundEffect.RESOURCE_RECEIVE)
                    }
                }
                is ClientCommand.UpgradeToCity -> add(0L to SoundEffect.BUILD_CITY)
                is ClientCommand.BuyDevCard -> add(0L to SoundEffect.BUY_DEV_CARD)
                is ClientCommand.PlayDevCard -> {
                    add(
                        0L to if (command.cardType == DevCardType.VITEZ) {
                            SoundEffect.PLAY_KNIGHT
                        } else {
                            SoundEffect.PLAY_DEV_CARD
                        }
                    )
                    if ((command.cardType == DevCardType.LETO_OBILJA || command.cardType == DevCardType.MONOPOL) &&
                        gainedResources.isNotEmpty()
                    ) {
                        add(650L to SoundEffect.RESOURCE_RECEIVE)
                    }
                }
                is ClientCommand.MoveRobber -> {
                    add(0L to SoundEffect.ROBBER_MOVE)
                    val prevCards = prevState.players[command.playerId]?.totalResources() ?: 0
                    val nextCards = nextState.players[command.playerId]?.totalResources() ?: 0
                    if (nextCards > prevCards) {
                        add(500L to SoundEffect.ROBBER_STEAL)
                    }
                }
                is ClientCommand.DiscardCards -> add(0L to SoundEffect.DISCARD)
                is ClientCommand.ProposeTrade -> add(0L to SoundEffect.TRADE_PROPOSED)
                is ClientCommand.RespondTrade -> {
                    add(0L to if (command.accepted) SoundEffect.TRADE_COMPLETE else SoundEffect.TRADE_DECLINED)
                }
                is ClientCommand.CancelTrade -> add(0L to SoundEffect.TRADE_DECLINED)
                is ClientCommand.BankTrade -> add(0L to SoundEffect.TRADE_COMPLETE)
                is ClientCommand.SelectBuildIntent -> add(0L to SoundEffect.UI_CLICK)
                is ClientCommand.EndTurn -> {
                    add(0L to SoundEffect.END_TURN)
                    add(320L to SoundEffect.TURN_START)
                }
                is ClientCommand.JoinGame -> Unit
            }

            if (claimedSpecialAward && !justWon) {
                add(700L to SoundEffect.SPECIAL_AWARD)
            }
            if (justWon) {
                add(700L to SoundEffect.VICTORY)
            }
        }

        soundManager.playSequence(viewModelScope, sequence)
    }

    fun playDevCardAsHost(cardType: DevCardType, params: DevCardParams = DevCardParams()) {
        val activeId = _gameState.value.activePlayerId ?: return
        applyHostCommand(ClientCommand.PlayDevCard(activeId, cardType, params))
    }

    fun bankTradeAsHost(give: ResourceType, receive: ResourceType) {
        val state = _gameState.value
        val activeId = state.activePlayerId ?: return
        val ratio = GameEngine.getTradeRatios(state, activeId).getValue(give)
        applyHostCommand(ClientCommand.BankTrade(activeId, give, ratio, receive))
    }

    override fun onCleared() {
        botJob?.cancel()
        musicManager.release()
        soundManager.release()
        nsdAdvertiser.stop()
        wsServer.stop()
        super.onCleared()
    }
}
