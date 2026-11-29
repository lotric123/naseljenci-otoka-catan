package si.otoknaseljencev.tablet.storage

import android.content.Context
import si.otoknaseljencev.shared.model.GameState
import si.otoknaseljencev.shared.protocol.ProtocolJson
import java.io.File

class GameStateStorage(context: Context) {

    private val saveFile = File(context.filesDir, "otok_naseljencev_stanje.json")

    fun hasSavedGame(): Boolean = saveFile.exists() && saveFile.length() > 0L

    fun save(state: GameState) {
        runCatching {
            val tmp = File(saveFile.parentFile, "otok_naseljencev_stanje.tmp")
            tmp.writeText(ProtocolJson.encodeToString(GameState.serializer(), state))
            if (saveFile.exists()) saveFile.delete()
            tmp.renameTo(saveFile)
        }
    }

    fun load(): GameState? {
        if (!saveFile.exists()) return null
        return runCatching {
            ProtocolJson.decodeFromString(GameState.serializer(), saveFile.readText())
        }.getOrNull()
    }

    fun clear() {
        runCatching {
            if (saveFile.exists()) saveFile.delete()
        }
    }
}
