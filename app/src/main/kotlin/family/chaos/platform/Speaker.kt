package family.chaos.platform

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/** Reads instructions aloud. Without a voice for the language it stays silent; the screens show everything too. */
class Speaker(context: Context, private val language: Locale) : TextToSpeech.OnInitListener {
    private val mutableAvailable = MutableStateFlow<Boolean?>(null)

    /** Null while the phone is still looking for a voice. */
    val available: StateFlow<Boolean?> = mutableAvailable
    var volume = 1f
    private var waiting: String? = null
    private val tts = TextToSpeech(context.applicationContext, this)

    override fun onInit(status: Int) {
        val ok = status == TextToSpeech.SUCCESS && tts.setLanguage(language) >= TextToSpeech.LANG_AVAILABLE
        if (ok) tts.setSpeechRate(0.9f)
        mutableAvailable.value = ok
        waiting?.let(::say)
        waiting = null
    }

    fun say(text: String) {
        when (mutableAvailable.value) {
            null -> waiting = text
            true -> if (volume > 0) {
                val options = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume) }
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, options, "instruction")
            }
            false -> Unit
        }
    }

    fun quiet() {
        waiting = null
        if (mutableAvailable.value == true) tts.stop()
    }

    fun release() = tts.shutdown()
}
