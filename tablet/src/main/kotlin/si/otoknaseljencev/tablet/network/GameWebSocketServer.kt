package si.otoknaseljencev.tablet.network

import android.content.Context
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.withCharset
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.RoutingCall
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import si.otoknaseljencev.shared.model.GameState
import si.otoknaseljencev.shared.protocol.ClientCommand
import si.otoknaseljencev.shared.protocol.ProtocolJson
import si.otoknaseljencev.shared.protocol.ServerMessage
import si.otoknaseljencev.shared.protocol.StateProjector
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.seconds

class GameWebSocketServer(
    context: Context,
    private val scope: CoroutineScope,
    private val onJoinRequest: suspend (ClientCommand.JoinGame, suspend (ServerMessage) -> Unit) -> String?,
    private val onCommand: suspend (playerId: String, command: ClientCommand, replyError: suspend (String) -> Unit) -> Unit,
    private val onDisconnect: suspend (playerId: String) -> Unit
) {

    companion object {
        const val DEFAULT_PORT = 8080
    }

    private val assets = context.applicationContext.assets
    private var server: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null
    private val sessions = ConcurrentHashMap<String, DefaultWebSocketServerSession>()

    fun start(port: Int = DEFAULT_PORT) {
        if (server != null) return
        server = embeddedServer(CIO, port = port, host = "0.0.0.0") {
            install(WebSockets) {
                pingPeriod = 15.seconds
                timeout = 30.seconds
                maxFrameSize = Long.MAX_VALUE
                masking = false
            }
            routing {
                get("/") {
                    serveAsset(call, "web/index.html", ContentType.Text.Html.withCharset(Charsets.UTF_8))
                }
                get("/styles.css") {
                    serveAsset(call, "web/styles.css", ContentType.Text.CSS.withCharset(Charsets.UTF_8))
                }
                get("/app.js") {
                    serveAsset(call, "web/app.js", ContentType.Application.JavaScript.withCharset(Charsets.UTF_8))
                }
                get("/manifest.webmanifest") {
                    serveAsset(call, "web/manifest.webmanifest", ContentType.parse("application/manifest+json"))
                }
                get("/favicon.svg") {
                    serveAsset(call, "web/favicon.svg", ContentType.Image.SVG)
                }
                get("/health") {
                    call.respondText("""{"status":"ok"}""", ContentType.Application.Json)
                }

                webSocket("/ws") {
                    var boundPlayerId: String? = null
                    val sendToThis: suspend (ServerMessage) -> Unit = { msg ->
                        val encoded = ProtocolJson.encodeToString(ServerMessage.serializer(), msg)
                        runCatching { send(Frame.Text(encoded)) }
                    }
                    try {
                        for (frame in incoming) {
                            if (frame !is Frame.Text) continue
                            val text = frame.readText()
                            val cmd = runCatching {
                                ProtocolJson.decodeFromString(ClientCommand.serializer(), text)
                            }.getOrNull()

                            if (cmd == null) {
                                sendToThis(ServerMessage.ActionError("Neveljaven format ukaza."))
                                continue
                            }

                            if (cmd is ClientCommand.JoinGame) {
                                val assignedId = onJoinRequest(cmd, sendToThis)
                                if (assignedId != null) {
                                    boundPlayerId = assignedId
                                    sessions[assignedId] = this
                                }
                            } else {
                                val playerId = boundPlayerId
                                if (playerId == null) {
                                    sendToThis(ServerMessage.ActionError("Najprej se prijavi v igro."))
                                } else {
                                    onCommand(playerId, cmd) { err ->
                                        sendToThis(ServerMessage.ActionError(err))
                                    }
                                }
                            }
                        }
                    } finally {
                        val pid = boundPlayerId
                        if (pid != null) {
                            sessions.remove(pid, this)
                            onDisconnect(pid)
                        }
                    }
                }
            }
        }.also {
            scope.launch(Dispatchers.IO) {
                it.start(wait = false)
            }
        }
    }

    suspend fun broadcastState(state: GameState) {
        val publicMsg = StateProjector.toPublicUpdate(state)
        val publicText = ProtocolJson.encodeToString(ServerMessage.serializer(), publicMsg)

        for ((playerId, session) in sessions.entries) {
            runCatching {
                session.send(Frame.Text(publicText))
                StateProjector.toPrivateHand(state, playerId)?.let { hand ->
                    val handText = ProtocolJson.encodeToString(ServerMessage.serializer(), hand)
                    session.send(Frame.Text(handText))
                }
            }
        }
    }

    private suspend fun serveAsset(
        call: RoutingCall,
        assetPath: String,
        contentType: ContentType
    ) {
        val bytes = runCatching {
            assets.open(assetPath).use { it.readBytes() }
        }.getOrNull()
        if (bytes == null) {
            call.respondText("Datoteka ni najdena.", status = HttpStatusCode.NotFound)
        } else {
            call.respondBytes(bytes, contentType)
        }
    }

    fun stop() {
        server?.stop(gracePeriodMillis = 300, timeoutMillis = 1000)
        server = null
        sessions.clear()
    }
}
