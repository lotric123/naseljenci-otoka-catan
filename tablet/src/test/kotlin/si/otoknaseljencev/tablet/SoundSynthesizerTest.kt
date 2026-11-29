package si.otoknaseljencev.tablet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import si.otoknaseljencev.shared.model.ResourceType
import si.otoknaseljencev.tablet.audio.SoundEffect
import si.otoknaseljencev.tablet.audio.SoundSynthesizer
import java.io.File
import kotlin.math.abs

class SoundSynthesizerTest {

    @Test
    fun allSoundEffectsProduceValidNonSilentWavBytesAndHaveAssetFiles() {
        val assetDir = listOf(
            File("src/main/assets/SFX/sfx"),
            File("tablet/src/main/assets/SFX/sfx")
        ).firstOrNull { it.isDirectory }
        assertTrue("Missing assets/SFX/sfx directory", assetDir != null)

        for (effect in SoundEffect.entries) {
            val assetFile = File(assetDir!!, effect.assetFileName)
            assertTrue("Missing WAV asset for $effect: ${assetFile.path}", assetFile.exists() && assetFile.length() > 44L)

            val samples = SoundSynthesizer.synthesizeSamples(effect)
            assertTrue("Samples empty for $effect", samples.isNotEmpty())
            val maxAmplitude = samples.maxOf { abs(it) }
            assertTrue("Silent waveform for $effect", maxAmplitude > 0.05f)

            val wav = SoundSynthesizer.generateWav(effect)
            assertEquals("WAV length mismatch for $effect", 44 + samples.size * 2, wav.size)
            assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
            assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
            assertEquals("fmt ", String(wav, 12, 4, Charsets.US_ASCII))
            assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))
        }
    }

    @Test
    fun everyResourceMapsToDedicatedSoundEffect() {
        val mapped = ResourceType.entries.map { SoundEffect.forResource(it) }.toSet()
        assertEquals(ResourceType.entries.size, mapped.size)
    }
}
