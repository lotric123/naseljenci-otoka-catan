package si.otoknaseljencev.tablet.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Plays background music tracks from `assets/SFX/` in a non-repeating shuffle cycle
 * at a soft ambient volume underneath tabletop SFX.
 */
class BackgroundMusicManager(
    context: Context,
    private val scope: CoroutineScope
) {
    companion object {
        private const val ASSET_DIR = "SFX"
        private const val PREF_NAME = "otok_naseljencev_audio"
        private const val PREF_MUSIC_MUTED = "music_muted"
        private const val TARGET_VOLUME = 0.22f
        private val SUPPORTED_EXTS = setOf("mp3", "ogg", "wav", "m4a", "flac", "aac")
    }

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    private val _isMuted = MutableStateFlow(prefs.getBoolean(PREF_MUSIC_MUTED, false))
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val allTracks: List<String> = runCatching {
        appContext.assets.list(ASSET_DIR).orEmpty()
            .filter { name ->
                val ext = name.substringAfterLast('.', "").lowercase()
                ext in SUPPORTED_EXTS
            }
            .sorted()
    }.getOrDefault(emptyList())

    private val shuffleQueue = ArrayDeque<String>()
    private var lastPlayedTrack: String? = null
    private var mediaPlayer: MediaPlayer? = null
    private var fadeJob: Job? = null

    private var isForegrounded = false
    private var isPrepared = false

    fun toggleMute() {
        setMuted(!_isMuted.value)
    }

    fun setMuted(muted: Boolean) {
        if (_isMuted.value == muted) return
        _isMuted.value = muted
        prefs.edit().putBoolean(PREF_MUSIC_MUTED, muted).apply()
        if (muted) {
            pauseInternal()
        } else if (isForegrounded) {
            startOrResume()
        }
    }

    fun onForeground() {
        isForegrounded = true
        if (!_isMuted.value) {
            startOrResume()
        }
    }

    fun onBackground() {
        isForegrounded = false
        pauseInternal()
    }

    private fun startOrResume() {
        if (allTracks.isEmpty() || _isMuted.value || !isForegrounded) return
        val mp = mediaPlayer
        if (mp != null && isPrepared) {
            if (!mp.isPlaying) {
                runCatching {
                    mp.setVolume(0.02f, 0.02f)
                    mp.start()
                    startFadeIn(mp)
                }.onFailure {
                    playNextTrack()
                }
            }
            return
        }
        if (mp == null) {
            playNextTrack()
        }
    }

    private fun pauseInternal() {
        fadeJob?.cancel()
        fadeJob = null
        val mp = mediaPlayer ?: return
        runCatching {
            if (isPrepared && mp.isPlaying) {
                mp.pause()
            }
        }
    }

    private fun nextShuffledTrack(): String? {
        if (allTracks.isEmpty()) return null
        if (shuffleQueue.isEmpty()) {
            val reshuffled = allTracks.shuffled().toMutableList()
            if (reshuffled.size > 1 && reshuffled.first() == lastPlayedTrack) {
                val swapIdx = (1 until reshuffled.size).random()
                val first = reshuffled[0]
                reshuffled[0] = reshuffled[swapIdx]
                reshuffled[swapIdx] = first
            }
            shuffleQueue.addAll(reshuffled)
        }
        return shuffleQueue.removeFirst().also { lastPlayedTrack = it }
    }

    private fun playNextTrack() {
        fadeJob?.cancel()
        fadeJob = null
        releasePlayer()

        if (allTracks.isEmpty() || _isMuted.value || !isForegrounded) return
        val trackName = nextShuffledTrack() ?: return

        val player = MediaPlayer()
        mediaPlayer = player
        isPrepared = false

        runCatching {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            appContext.assets.openFd("$ASSET_DIR/$trackName").use { afd ->
                player.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            }
            player.setOnPreparedListener { prepared ->
                isPrepared = true
                if (!_isMuted.value && isForegrounded) {
                    prepared.setVolume(0.02f, 0.02f)
                    prepared.start()
                    startFadeIn(prepared)
                }
            }
            player.setOnCompletionListener {
                if (!_isMuted.value && isForegrounded) {
                    playNextTrack()
                } else {
                    releasePlayer()
                }
            }
            player.setOnErrorListener { _, _, _ ->
                releasePlayer()
                if (!_isMuted.value && isForegrounded && allTracks.size > 1) {
                    playNextTrack()
                }
                true
            }
            player.prepareAsync()
        }.onFailure {
            releasePlayer()
        }
    }

    private fun startFadeIn(player: MediaPlayer) {
        fadeJob?.cancel()
        fadeJob = scope.launch {
            val steps = 12
            for (step in 1..steps) {
                delay(100L)
                if (_isMuted.value || !isForegrounded || mediaPlayer !== player) return@launch
                val vol = 0.02f + (TARGET_VOLUME - 0.02f) * (step.toFloat() / steps)
                runCatching { player.setVolume(vol, vol) }
            }
        }
    }

    private fun releasePlayer() {
        isPrepared = false
        val mp = mediaPlayer
        mediaPlayer = null
        if (mp != null) {
            runCatching {
                if (mp.isPlaying) mp.stop()
            }
            runCatching { mp.release() }
        }
    }

    fun release() {
        fadeJob?.cancel()
        fadeJob = null
        releasePlayer()
    }
}
