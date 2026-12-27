package family.chaos.platform

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import family.chaos.audio.Sound
import family.chaos.audio.Synth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** Plays the computed sounds with little delay. */
class SoundPlayer(context: Context, scope: CoroutineScope) {
    private val pool = SoundPool.Builder()
        .setMaxStreams(8)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()
    private val ids = ConcurrentHashMap<Sound, Int>()
    private val loaded = ConcurrentHashMap.newKeySet<Int>()
    private var musicStream = 0
    private var musicWanted = false

    var volume = 1f
    var musicVolume = 0f
        set(value) {
            field = value
            if (musicStream != 0) pool.setVolume(musicStream, value, value)
        }

    init {
        pool.setOnLoadCompleteListener { _, id, status ->
            if (status == 0) loaded += id
            if (id == ids[Sound.MUSIC]) scope.launch(Dispatchers.Main) { music(musicWanted) }
        }
        scope.launch(Dispatchers.IO) {
            val folder = File(context.cacheDir, "sounds").apply { mkdirs() }
            for (sound in Sound.entries) {
                try {
                    val file = File(folder, "${sound.name}.wav")
                    file.writeBytes(Synth.wav(sound))
                    ids[sound] = pool.load(file.path, 1)
                } catch (_: IOException) {
                    // No space left: the game goes on without this sound.
                }
            }
        }
    }

    fun play(sound: Sound, strength: Float = 1f) {
        val id = ids[sound]?.takeIf { it in loaded } ?: return
        val level = volume * strength
        if (level > 0) pool.play(id, level, level, 1, 0, 1f)
    }

    fun music(on: Boolean) {
        musicWanted = on
        val id = ids[Sound.MUSIC]?.takeIf { it in loaded }
        if (on && musicStream == 0 && id != null) {
            musicStream = pool.play(id, musicVolume, musicVolume, 0, -1, 1f)
        } else if (!on && musicStream != 0) {
            pool.stop(musicStream)
            musicStream = 0
        }
    }

    fun release() = pool.release()
}
