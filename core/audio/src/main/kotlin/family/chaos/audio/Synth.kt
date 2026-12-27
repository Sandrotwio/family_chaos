package family.chaos.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/** Every sound in the game. The first six carry the names of the orchestra instruments. */
enum class Sound { DRUM, PIANO, BELL, TAMBOURINE, XYLOPHONE, TRIANGLE, GOOD, TRY_AGAIN, TRANSFER, CELEBRATE, KNOCK, MUSIC }

/** Computes all sounds from formulas, so the app ships no recordings and no foreign licences. */
object Synth {
    const val RATE = 32_000

    /** The sound as a complete mono 16-bit WAV file. */
    fun wav(sound: Sound): ByteArray {
        val samples = render(sound)
        val out = ByteArray(44 + samples.size * 2)
        fun text(at: Int, value: String) = value.forEachIndexed { i, c -> out[at + i] = c.code.toByte() }
        fun number(at: Int, value: Int, bytes: Int) = repeat(bytes) { out[at + it] = (value shr (8 * it)).toByte() }
        text(0, "RIFF"); number(4, 36 + samples.size * 2, 4); text(8, "WAVEfmt ")
        number(16, 16, 4); number(20, 1, 2); number(22, 1, 2)
        number(24, RATE, 4); number(28, RATE * 2, 4); number(32, 2, 2); number(34, 16, 2)
        text(36, "data"); number(40, samples.size * 2, 4)
        samples.forEachIndexed { i, s -> number(44 + i * 2, s.toInt(), 2) }
        return out
    }

    fun render(sound: Sound): ShortArray = when (sound) {
        Sound.DRUM -> mix(0.7) { t, noise ->
            sin(2 * PI * (62 * t + 9 * (1 - exp(-28 * t)))) * exp(-6 * t) + 0.25 * noise() * exp(-70 * t)
        }
        Sound.PIANO -> mix(1.2) { t, _ -> piano(261.63, t) }
        Sound.BELL -> mix(1.6) { t, _ -> partials(t, 880.0, 1.0 to 1.0, 2.0 to 0.6, 2.4 to 0.4, 3.0 to 0.25, 4.5 to 0.15) * exp(-3 * t) }
        Sound.TAMBOURINE -> mix(0.5) { t, noise ->
            (0.6 * noise() + 0.4 * partials(t, 5200.0, 1.0 to 1.0, 1.31 to 0.8, 1.73 to 0.6)) * exp(-11 * t) * (0.65 + 0.35 * sin(2 * PI * 26 * t))
        }
        Sound.XYLOPHONE -> mix(0.6) { t, _ -> wood(1046.5, t) }
        Sound.TRIANGLE -> mix(1.8) { t, _ -> partials(t, 2637.0, 1.0 to 1.0, 2.71 to 0.5, 4.16 to 0.25) * exp(-2.6 * t) * 0.7 }
        Sound.GOOD -> tune(0.11, 523.25, 783.99)
        Sound.TRY_AGAIN -> tune(0.16, 392.0, 349.23, volume = 0.5)
        Sound.TRANSFER -> mix(0.5) { t, _ -> sin(2 * PI * (300 * t + 900 * t * t)) * sin(PI * t / 0.5) * 0.6 }
        Sound.CELEBRATE -> tune(0.13, 523.25, 659.25, 783.99, 1046.5, 783.99, 1046.5)
        Sound.KNOCK -> mix(0.09) { t, _ -> sin(2 * PI * 210 * t) * exp(-55 * t) * 0.6 }
        Sound.MUSIC -> music()
    }

    private fun partials(t: Double, base: Double, vararg parts: Pair<Double, Double>) =
        parts.sumOf { (ratio, level) -> level * sin(2 * PI * base * ratio * t) } / parts.sumOf { it.second }

    private fun piano(f: Double, t: Double) = (1..5).sumOf { n -> sin(2 * PI * f * n * t) * exp(-(2.2 + n) * t) / n.toDouble().pow(1.3) } * 0.6

    private fun wood(f: Double, t: Double) = (sin(2 * PI * f * t) * exp(-8 * t) + 0.3 * sin(2 * PI * f * 3.9 * t) * exp(-25 * t)) * 0.8

    private fun tune(step: Double, vararg notes: Double, volume: Double = 1.0) = mix(step * notes.size + 0.35) { t, _ ->
        notes.withIndex().sumOf { (i, f) -> (t - i * step).let { if (it < 0) 0.0 else wood(f, it) * min(1.0, it * 400) } } * volume * 0.8
    }

    /** Eight quiet bars that loop without a click. */
    private fun music(): ShortArray {
        val beat = 0.42
        val chords = listOf(
            listOf(261.63, 329.63, 392.0), listOf(220.0, 261.63, 329.63), listOf(174.61, 220.0, 261.63), listOf(196.0, 246.94, 293.66),
        )
        val tune = listOf(4, 2, 1, 2, 4, 4, -1, 2, 3, 1, 0, 1, 3, -1, 2, -1)
        val length = beat * 16
        val notes = buildList {
            repeat(16) { i ->
                val chord = chords[i / 4]
                add(Triple(i * beat, chord[i % 3], 0.35))
                if (tune[i] >= 0) add(Triple(i * beat, chord[tune[i] % 3] * if (tune[i] >= 3) 4 else 2, 0.4))
            }
        }
        val out = DoubleArray((length * RATE).toInt())
        for ((start, f, level) in notes) {
            val first = (start * RATE).toInt()
            // The tail wraps around to the beginning, which hides the seam.
            for (i in 0 until RATE) {
                val t = i.toDouble() / RATE
                out[(first + i) % out.size] += wood(f, t) * level * min(1.0, t * 300) * min(1.0, (1 - t) * 20)
            }
        }
        return ShortArray(out.size) { (tanh(out[it]) * 16_000).toInt().toShort() }
    }

    private inline fun mix(seconds: Double, crossinline wave: (Double, () -> Double) -> Double): ShortArray {
        val random = Random(1)
        val noise = { random.nextDouble(-1.0, 1.0) }
        val count = (seconds * RATE).toInt()
        return ShortArray(count) { i ->
            val t = i.toDouble() / RATE
            val edge = min(1.0, i / 40.0) * min(1.0, (count - i) / 400.0)
            (tanh(wave(t, noise) * edge) * 28_000).toInt().toShort()
        }
    }
}
