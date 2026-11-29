package si.otoknaseljencev.tablet.audio

import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/**
 * Pure Kotlin procedural PCM/WAV synthesizer for all tabletop sound effects.
 * Zero Android dependencies so it can run directly in JVM unit tests.
 */
object SoundSynthesizer {

    const val SAMPLE_RATE = 44_100
    private const val TWO_PI = 2.0 * PI

    fun generateWav(effect: SoundEffect): ByteArray {
        val samples = synthesizeSamples(effect)
        return toWavBytes(samples)
    }

    fun synthesizeSamples(effect: SoundEffect): FloatArray {
        val rng = Random(effect.ordinal * 7919 + 1337)
        return when (effect) {
            SoundEffect.DICE_ROLL -> buildDiceRoll(rng)
            SoundEffect.ROBBER_SEVEN -> buildRobberSeven()
            SoundEffect.RESOURCE_LES -> buildWoodChop()
            SoundEffect.RESOURCE_GLINA -> buildClayThump(rng)
            SoundEffect.RESOURCE_VOLNA -> buildWoolFlute()
            SoundEffect.RESOURCE_ZITO -> buildWheatSwish(rng)
            SoundEffect.RESOURCE_RUDA -> buildOreClink()
            SoundEffect.RESOURCE_RECEIVE -> buildBuyDevCard(rng)
            SoundEffect.BUILD_ROAD -> buildRoad(rng)
            SoundEffect.BUILD_SETTLEMENT -> buildSettlement()
            SoundEffect.BUILD_CITY -> buildCity()
            SoundEffect.BUY_DEV_CARD -> buildBuyDevCard(rng)
            SoundEffect.PLAY_KNIGHT -> buildPlayKnight()
            SoundEffect.PLAY_DEV_CARD -> buildPlayDevCard()
            SoundEffect.DISCARD -> buildDiscard(rng)
            SoundEffect.ROBBER_MOVE -> buildRobberMove()
            SoundEffect.ROBBER_STEAL -> buildTradeProposed()
            SoundEffect.TRADE_PROPOSED -> buildTradeProposed()
            SoundEffect.TRADE_COMPLETE -> buildTradeComplete()
            SoundEffect.TRADE_DECLINED -> buildUndo()
            SoundEffect.SPECIAL_AWARD -> buildGameStart()
            SoundEffect.END_TURN -> buildEndTurn()
            SoundEffect.TURN_START -> buildGameStart()
            SoundEffect.UI_CLICK -> buildError()
            SoundEffect.ERROR -> buildError()
            SoundEffect.VICTORY -> buildVictory()
        }
    }

    private fun newBuffer(durationSec: Double): FloatArray =
        FloatArray((durationSec * SAMPLE_RATE).toInt().coerceAtLeast(1))

    private fun mixTone(
        buf: FloatArray,
        startSec: Double,
        durationSec: Double,
        freqStart: Double,
        freqEnd: Double = freqStart,
        amp: Double = 0.5,
        decayRate: Double = 10.0,
        harmonic2: Double = 0.25,
        harmonic3: Double = 0.08
    ) {
        val startIdx = (startSec * SAMPLE_RATE).toInt().coerceAtLeast(0)
        val count = (durationSec * SAMPLE_RATE).toInt()
        val endIdx = (startIdx + count).coerceAtMost(buf.size)
        var phase = 0.0
        for (i in startIdx until endIdx) {
            val t = (i - startIdx).toDouble() / SAMPLE_RATE
            val progress = (t / durationSec).coerceIn(0.0, 1.0)
            val freq = freqStart + (freqEnd - freqStart) * progress
            phase += TWO_PI * freq / SAMPLE_RATE
            val attack = (t / 0.004).coerceIn(0.0, 1.0)
            val env = attack * exp(-decayRate * t) * (1.0 - progress * 0.15)
            val wave = sin(phase) + harmonic2 * sin(2.0 * phase) + harmonic3 * sin(3.0 * phase)
            buf[i] += (wave * env * amp).toFloat()
        }
    }

    private fun mixNoiseBurst(
        buf: FloatArray,
        startSec: Double,
        durationSec: Double,
        amp: Double,
        decayRate: Double,
        rng: Random,
        lowPassAlpha: Double = 0.35,
        highPassAlpha: Double = 0.0
    ) {
        val startIdx = (startSec * SAMPLE_RATE).toInt().coerceAtLeast(0)
        val count = (durationSec * SAMPLE_RATE).toInt()
        val endIdx = (startIdx + count).coerceAtMost(buf.size)
        var lpState = 0.0
        var prevIn = 0.0
        var hpState = 0.0
        for (i in startIdx until endIdx) {
            val t = (i - startIdx).toDouble() / SAMPLE_RATE
            val raw = rng.nextDouble() * 2.0 - 1.0
            lpState += lowPassAlpha * (raw - lpState)
            var filtered = lpState
            if (highPassAlpha > 0.0) {
                hpState = highPassAlpha * (hpState + filtered - prevIn)
                prevIn = filtered
                filtered = hpState
            }
            val attack = (t / 0.002).coerceIn(0.0, 1.0)
            val env = attack * exp(-decayRate * t)
            buf[i] += (filtered * env * amp).toFloat()
        }
    }

    private fun buildDiceRoll(rng: Random): FloatArray {
        val buf = newBuffer(0.56)
        val hits = doubleArrayOf(0.0, 0.06, 0.125, 0.195, 0.275, 0.355, 0.445)
        for ((idx, t0) in hits.withIndex()) {
            val scale = 1.0 - idx * 0.09
            val baseFreq = 460.0 + (idx % 3) * 180.0 + rng.nextDouble(-35.0, 35.0)
            mixNoiseBurst(buf, t0, 0.032, amp = 0.38 * scale, decayRate = 85.0, rng = rng, lowPassAlpha = 0.45)
            mixTone(buf, t0, 0.055, baseFreq, baseFreq * 0.85, amp = 0.34 * scale, decayRate = 55.0, harmonic2 = 0.4, harmonic3 = 0.15)
        }
        return buf
    }

    private fun buildWoodChop(): FloatArray {
        val buf = newBuffer(0.32)
        mixTone(buf, 0.00, 0.13, 310.0, 275.0, amp = 0.65, decayRate = 22.0, harmonic2 = 0.35, harmonic3 = 0.12)
        mixTone(buf, 0.11, 0.18, 465.0, 440.0, amp = 0.55, decayRate = 18.0, harmonic2 = 0.28, harmonic3 = 0.08)
        return buf
    }

    private fun buildClayThump(rng: Random): FloatArray {
        val buf = newBuffer(0.30)
        mixTone(buf, 0.00, 0.24, 265.0, 170.0, amp = 0.72, decayRate = 16.0, harmonic2 = 0.2, harmonic3 = 0.0)
        mixNoiseBurst(buf, 0.00, 0.06, amp = 0.22, decayRate = 45.0, rng = rng, lowPassAlpha = 0.20)
        return buf
    }

    private fun buildWoolFlute(): FloatArray {
        val buf = newBuffer(0.36)
        val count = buf.size
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val vib = 14.0 * sin(TWO_PI * 12.0 * t)
            val glide = 490.0 + 75.0 * sin(PI * (t / 0.36)) + vib
            phase += TWO_PI * glide / SAMPLE_RATE
            val attack = (t / 0.018).coerceIn(0.0, 1.0)
            val env = attack * exp(-6.5 * t)
            val wave = sin(phase) + 0.3 * sin(2.0 * phase)
            buf[i] += (wave * env * 0.48).toFloat()
        }
        mixTone(buf, 0.14, 0.20, 740.0, 740.0, amp = 0.22, decayRate = 14.0, harmonic2 = 0.1, harmonic3 = 0.0)
        return buf
    }

    private fun buildWheatSwish(rng: Random): FloatArray {
        val buf = newBuffer(0.34)
        mixNoiseBurst(buf, 0.00, 0.18, amp = 0.42, decayRate = 14.0, rng = rng, lowPassAlpha = 0.65, highPassAlpha = 0.85)
        mixTone(buf, 0.05, 0.22, 659.25, 659.25, amp = 0.32, decayRate = 12.0, harmonic2 = 0.18, harmonic3 = 0.0)
        mixTone(buf, 0.12, 0.21, 987.77, 987.77, amp = 0.30, decayRate = 12.0, harmonic2 = 0.15, harmonic3 = 0.0)
        return buf
    }

    private fun buildOreClink(): FloatArray {
        val buf = newBuffer(0.42)
        mixTone(buf, 0.00, 0.36, 1180.0, 1180.0, amp = 0.36, decayRate = 12.0, harmonic2 = 0.0, harmonic3 = 0.0)
        mixTone(buf, 0.00, 0.32, 2190.0, 2190.0, amp = 0.28, decayRate = 14.0, harmonic2 = 0.0, harmonic3 = 0.0)
        mixTone(buf, 0.00, 0.25, 3420.0, 3420.0, amp = 0.18, decayRate = 18.0, harmonic2 = 0.0, harmonic3 = 0.0)
        mixTone(buf, 0.09, 0.30, 1480.0, 1480.0, amp = 0.26, decayRate = 13.0, harmonic2 = 0.0, harmonic3 = 0.0)
        return buf
    }

    private fun buildRoad(rng: Random): FloatArray {
        val buf = newBuffer(0.30)
        mixNoiseBurst(buf, 0.00, 0.07, amp = 0.45, decayRate = 38.0, rng = rng, lowPassAlpha = 0.28)
        mixTone(buf, 0.00, 0.12, 195.0, 130.0, amp = 0.55, decayRate = 24.0, harmonic2 = 0.2, harmonic3 = 0.0)
        mixNoiseBurst(buf, 0.11, 0.06, amp = 0.35, decayRate = 42.0, rng = rng, lowPassAlpha = 0.32)
        mixTone(buf, 0.11, 0.14, 235.0, 170.0, amp = 0.45, decayRate = 22.0, harmonic2 = 0.2, harmonic3 = 0.0)
        return buf
    }

    private fun buildSettlement(): FloatArray {
        val buf = newBuffer(0.46)
        mixTone(buf, 0.00, 0.08, 420.0, 360.0, amp = 0.45, decayRate = 38.0)
        mixTone(buf, 0.08, 0.08, 480.0, 420.0, amp = 0.45, decayRate = 38.0)
        mixTone(buf, 0.16, 0.24, 523.25, 523.25, amp = 0.38, decayRate = 11.0)
        mixTone(buf, 0.21, 0.22, 659.25, 659.25, amp = 0.34, decayRate = 11.0)
        mixTone(buf, 0.26, 0.20, 783.99, 783.99, amp = 0.34, decayRate = 10.0)
        return buf
    }

    private fun buildCity(): FloatArray {
        val buf = newBuffer(0.62)
        mixTone(buf, 0.00, 0.22, 130.81, 98.0, amp = 0.65, decayRate = 14.0)
        mixTone(buf, 0.08, 0.44, 261.63, 261.63, amp = 0.34, decayRate = 6.5)
        mixTone(buf, 0.16, 0.40, 392.00, 392.00, amp = 0.32, decayRate = 6.5)
        mixTone(buf, 0.24, 0.36, 523.25, 523.25, amp = 0.34, decayRate = 6.0)
        mixTone(buf, 0.32, 0.30, 659.25, 659.25, amp = 0.36, decayRate = 5.5)
        return buf
    }

    private fun buildBuyDevCard(rng: Random): FloatArray {
        val buf = newBuffer(0.42)
        mixNoiseBurst(buf, 0.00, 0.07, amp = 0.36, decayRate = 45.0, rng = rng, lowPassAlpha = 0.7, highPassAlpha = 0.8)
        mixTone(buf, 0.05, 0.25, 880.0, 880.0, amp = 0.28, decayRate = 11.0, harmonic2 = 0.15, harmonic3 = 0.0)
        mixTone(buf, 0.12, 0.25, 1108.73, 1108.73, amp = 0.26, decayRate = 11.0, harmonic2 = 0.12, harmonic3 = 0.0)
        mixTone(buf, 0.19, 0.23, 1318.51, 1318.51, amp = 0.28, decayRate = 10.0, harmonic2 = 0.10, harmonic3 = 0.0)
        return buf
    }

    private fun buildPlayKnight(): FloatArray {
        val buf = newBuffer(0.48)
        mixTone(buf, 0.00, 0.42, 920.0, 915.0, amp = 0.34, decayRate = 8.5, harmonic2 = 0.0, harmonic3 = 0.0)
        mixTone(buf, 0.00, 0.38, 1890.0, 1890.0, amp = 0.25, decayRate = 10.0, harmonic2 = 0.0, harmonic3 = 0.0)
        mixTone(buf, 0.00, 0.30, 2940.0, 2940.0, amp = 0.16, decayRate = 13.0, harmonic2 = 0.0, harmonic3 = 0.0)
        mixTone(buf, 0.10, 0.34, 659.25, 659.25, amp = 0.30, decayRate = 9.0, harmonic2 = 0.2, harmonic3 = 0.0)
        return buf
    }

    private fun buildPlayDevCard(): FloatArray {
        val buf = newBuffer(0.52)
        val notes = doubleArrayOf(587.33, 739.99, 880.0, 1174.66)
        notes.forEachIndexed { idx, freq ->
            mixTone(buf, idx * 0.075, 0.28, freq, freq, amp = 0.32, decayRate = 9.5, harmonic2 = 0.18, harmonic3 = 0.0)
        }
        return buf
    }

    private fun buildRobberSeven(): FloatArray {
        val buf = newBuffer(0.60)
        mixTone(buf, 0.00, 0.32, 146.83, 110.0, amp = 0.65, decayRate = 7.5, harmonic2 = 0.35, harmonic3 = 0.15)
        mixTone(buf, 0.18, 0.40, 207.65, 103.83, amp = 0.50, decayRate = 6.5, harmonic2 = 0.3, harmonic3 = 0.1)
        return buf
    }

    private fun buildRobberMove(): FloatArray {
        val buf = newBuffer(0.32)
        mixTone(buf, 0.00, 0.14, 330.0, 247.0, amp = 0.45, decayRate = 18.0)
        mixTone(buf, 0.12, 0.18, 220.0, 165.0, amp = 0.45, decayRate = 16.0)
        return buf
    }

    private fun buildDiscard(rng: Random): FloatArray {
        val buf = newBuffer(0.28)
        mixNoiseBurst(buf, 0.00, 0.16, amp = 0.38, decayRate = 16.0, rng = rng, lowPassAlpha = 0.5, highPassAlpha = 0.65)
        mixTone(buf, 0.02, 0.20, 440.0, 293.66, amp = 0.34, decayRate = 14.0, harmonic2 = 0.15, harmonic3 = 0.0)
        return buf
    }

    private fun buildTradeProposed(): FloatArray {
        val buf = newBuffer(0.32)
        mixTone(buf, 0.00, 0.16, 392.0, 392.0, amp = 0.38, decayRate = 14.0, harmonic2 = 0.18, harmonic3 = 0.0)
        mixTone(buf, 0.11, 0.20, 493.88, 493.88, amp = 0.40, decayRate = 12.0, harmonic2 = 0.18, harmonic3 = 0.0)
        return buf
    }

    private fun buildTradeComplete(): FloatArray {
        val buf = newBuffer(0.38)
        mixTone(buf, 0.00, 0.22, 2349.32, 2349.32, amp = 0.32, decayRate = 16.0, harmonic2 = 0.0, harmonic3 = 0.0)
        mixTone(buf, 0.00, 0.18, 3520.0, 3520.0, amp = 0.18, decayRate = 20.0, harmonic2 = 0.0, harmonic3 = 0.0)
        mixTone(buf, 0.09, 0.26, 2637.02, 2637.02, amp = 0.34, decayRate = 14.0, harmonic2 = 0.0, harmonic3 = 0.0)
        mixTone(buf, 0.09, 0.22, 3951.07, 3951.07, amp = 0.20, decayRate = 18.0, harmonic2 = 0.0, harmonic3 = 0.0)
        return buf
    }

    private fun buildEndTurn(): FloatArray {
        val buf = newBuffer(0.36)
        mixTone(buf, 0.00, 0.18, 659.25, 659.25, amp = 0.40, decayRate = 12.0, harmonic2 = 0.2, harmonic3 = 0.0)
        mixTone(buf, 0.11, 0.24, 880.0, 880.0, amp = 0.44, decayRate = 10.0, harmonic2 = 0.18, harmonic3 = 0.0)
        return buf
    }

    private fun buildUndo(): FloatArray {
        val buf = newBuffer(0.28)
        mixTone(buf, 0.00, 0.13, 659.25, 659.25, amp = 0.36, decayRate = 16.0, harmonic2 = 0.15, harmonic3 = 0.0)
        mixTone(buf, 0.09, 0.18, 523.25, 523.25, amp = 0.38, decayRate = 14.0, harmonic2 = 0.15, harmonic3 = 0.0)
        return buf
    }

    private fun buildGameStart(): FloatArray {
        val buf = newBuffer(0.55)
        mixTone(buf, 0.00, 0.24, 523.25, 523.25, amp = 0.36, decayRate = 9.0)
        mixTone(buf, 0.11, 0.24, 659.25, 659.25, amp = 0.36, decayRate = 9.0)
        mixTone(buf, 0.22, 0.32, 783.99, 783.99, amp = 0.42, decayRate = 7.5)
        return buf
    }

    private fun buildVictory(): FloatArray {
        val buf = newBuffer(1.30)
        val notes = listOf(
            0.00 to 523.25,
            0.13 to 659.25,
            0.26 to 783.99,
            0.40 to 1046.50,
            0.58 to 783.99,
            0.72 to 1046.50
        )
        for ((idx, pair) in notes.withIndex()) {
            val dur = if (idx == notes.lastIndex) 0.56 else 0.20
            val decay = if (idx == notes.lastIndex) 4.2 else 9.0
            mixTone(buf, pair.first, dur, pair.second, pair.second, amp = 0.42, decayRate = decay)
        }
        mixTone(buf, 0.72, 0.56, 523.25, 523.25, amp = 0.28, decayRate = 4.2)
        mixTone(buf, 0.72, 0.56, 659.25, 659.25, amp = 0.24, decayRate = 4.2)
        return buf
    }

    private fun buildError(): FloatArray {
        val buf = newBuffer(0.18)
        mixTone(buf, 0.00, 0.16, 165.0, 130.0, amp = 0.50, decayRate = 18.0, harmonic2 = 0.3, harmonic3 = 0.1)
        return buf
    }

    fun toWavBytes(samples: FloatArray): ByteArray {
        var peak = 0.0
        for (s in samples) {
            val a = abs(s.toDouble())
            if (a > peak) peak = a
        }
        val gain = if (peak > 0.92) 0.92 / peak else 1.0

        val dataSize = samples.size * 2
        val totalSize = 44 + dataSize
        val out = ByteArrayOutputStream(totalSize)

        fun writeAscii(text: String) {
            for (ch in text) out.write(ch.code)
        }
        fun writeIntLE(v: Int) {
            out.write(v and 0xFF)
            out.write((v ushr 8) and 0xFF)
            out.write((v ushr 16) and 0xFF)
            out.write((v ushr 24) and 0xFF)
        }
        fun writeShortLE(v: Int) {
            out.write(v and 0xFF)
            out.write((v ushr 8) and 0xFF)
        }

        writeAscii("RIFF")
        writeIntLE(36 + dataSize)
        writeAscii("WAVE")
        writeAscii("fmt ")
        writeIntLE(16)            // PCM chunk size
        writeShortLE(1)           // PCM format
        writeShortLE(1)           // Mono
        writeIntLE(SAMPLE_RATE)   // Sample rate
        writeIntLE(SAMPLE_RATE * 2) // Byte rate
        writeShortLE(2)           // Block align
        writeShortLE(16)          // Bits per sample
        writeAscii("data")
        writeIntLE(dataSize)

        for (s in samples) {
            val limited = tanh(s * gain)
            val pcm = (limited * 32767.0).toInt().coerceIn(-32768, 32767)
            writeShortLE(pcm)
        }
        return out.toByteArray()
    }
}
