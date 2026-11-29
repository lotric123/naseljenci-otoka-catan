package si.otoknaseljencev.tablet.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class TableSoundManager(
    context: Context,
    scope: CoroutineScope
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("otok_naseljencev_audio", Context.MODE_PRIVATE)
    private val _isMuted = MutableStateFlow(prefs.getBoolean("muted", false))
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val soundIds = ConcurrentHashMap<SoundEffect, Int>()
    private val readyIds = ConcurrentHashMap<Int, Boolean>()

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(8)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    init {
        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) {
                readyIds[sampleId] = true
            }
        }

        val fallbackDir = File(appContext.cacheDir, "sfx_v1").apply { mkdirs() }
        scope.launch(Dispatchers.IO) {
            for (effect in SoundEffect.entries) {
                val loadedId = runCatching {
                    appContext.assets.openFd("SFX/sfx/${effect.assetFileName}").use { afd ->
                        soundPool.load(afd, 1)
                    }
                }.getOrNull()

                if (loadedId != null && loadedId > 0) {
                    soundIds[effect] = loadedId
                } else {
                    runCatching {
                        val file = File(fallbackDir, "${effect.name.lowercase()}.wav")
                        if (!file.exists() || file.length() <= 44L) {
                            file.writeBytes(SoundSynthesizer.generateWav(effect))
                        }
                        val id = soundPool.load(file.absolutePath, 1)
                        soundIds[effect] = id
                    }
                }
            }
        }
    }

    fun toggleMute() {
        val next = !_isMuted.value
        _isMuted.value = next
        prefs.edit().putBoolean("muted", next).apply()
    }

    fun play(effect: SoundEffect, volume: Float = 1f) {
        if (_isMuted.value) return
        val id = soundIds[effect] ?: return
        if (readyIds[id] != true) return
        soundPool.play(id, volume, volume, 1, 0, 1.0f)
    }

    fun playSequence(scope: CoroutineScope, items: List<Pair<Long, SoundEffect>>) {
        if (_isMuted.value || items.isEmpty()) return
        for ((delayMs, effect) in items) {
            if (delayMs <= 0L) {
                play(effect)
            } else {
                scope.launch {
                    delay(delayMs)
                    play(effect)
                }
            }
        }
    }

    fun release() {
        runCatching { soundPool.release() }
        soundIds.clear()
        readyIds.clear()
    }
}
