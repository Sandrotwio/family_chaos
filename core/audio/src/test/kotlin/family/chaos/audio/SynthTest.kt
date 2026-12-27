package family.chaos.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import javax.sound.sampled.AudioSystem
import kotlin.math.abs

class SynthTest {
    @Test
    fun `every sound is a valid, audible wav file that starts and ends quietly`() {
        for (sound in Sound.entries) {
            val stream = AudioSystem.getAudioInputStream(ByteArrayInputStream(Synth.wav(sound)))
            assertEquals(Synth.RATE.toFloat(), stream.format.sampleRate)
            val samples = Synth.render(sound)
            assertEquals(samples.size.toLong(), stream.frameLength)
            assertTrue("$sound is too quiet", samples.maxOf { abs(it.toInt()) } > 6_000)
            assertTrue("$sound clicks", abs(samples.first() - samples.last()) < 2_500)
            // SoundPool on Android refuses sounds above one megabyte.
            assertTrue("$sound is too big", samples.size * 2 < 1_000_000)
        }
    }
}
