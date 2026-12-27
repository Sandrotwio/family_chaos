package family.chaos.platform

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import family.chaos.protocol.Achievement
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class Settings(
    val sounds: Float = 0.9f,
    val speech: Float = 1f,
    val music: Float = 0.25f,
    val vibration: Boolean = true,
    val calm: Boolean = false,
    val touchBall: Boolean = false,
    val name: String = "",
    val avatar: String = "",
    val players: Int = 1,
    val awards: Set<Achievement> = emptySet(),
)

private val Context.store by preferencesDataStore("settings")

class SettingsStore(private val context: Context) {
    val settings: Flow<Settings> = context.store.data.map { it.read() }

    suspend fun update(change: (Settings) -> Settings) {
        context.store.edit { stored ->
            val next = change(stored.read())
            stored[SOUNDS] = next.sounds
            stored[SPEECH] = next.speech
            stored[MUSIC] = next.music
            stored[VIBRATION] = next.vibration
            stored[CALM] = next.calm
            stored[TOUCH_BALL] = next.touchBall
            stored[NAME] = next.name
            stored[AVATAR] = next.avatar
            stored[PLAYERS] = next.players
            stored[AWARDS] = next.awards.map { it.name }.toSet()
        }
    }

    private fun Preferences.read() = Settings().let { d ->
        Settings(
            sounds = this[SOUNDS] ?: d.sounds,
            speech = this[SPEECH] ?: d.speech,
            music = this[MUSIC] ?: d.music,
            vibration = this[VIBRATION] ?: d.vibration,
            calm = this[CALM] ?: d.calm,
            touchBall = this[TOUCH_BALL] ?: d.touchBall,
            name = this[NAME] ?: d.name,
            avatar = this[AVATAR] ?: d.avatar,
            players = this[PLAYERS] ?: d.players,
            awards = Achievement.entries.filter { it.name in this[AWARDS].orEmpty() }.toSet(),
        )
    }

    private companion object {
        val SOUNDS = floatPreferencesKey("sounds")
        val SPEECH = floatPreferencesKey("speech")
        val MUSIC = floatPreferencesKey("music")
        val VIBRATION = booleanPreferencesKey("vibration")
        val CALM = booleanPreferencesKey("calm")
        val TOUCH_BALL = booleanPreferencesKey("touch_ball")
        val NAME = stringPreferencesKey("name")
        val AVATAR = stringPreferencesKey("avatar")
        val PLAYERS = intPreferencesKey("players")
        val AWARDS = stringSetPreferencesKey("awards")
    }
}
