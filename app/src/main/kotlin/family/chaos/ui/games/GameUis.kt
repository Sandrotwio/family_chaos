package family.chaos.ui.games

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import family.chaos.R
import family.chaos.audio.Sound
import family.chaos.games.animal.AnimalView
import family.chaos.games.ball.BallView
import family.chaos.games.orchestra.OrchestraView
import family.chaos.protocol.DeviceView
import family.chaos.protocol.Protocol
import family.chaos.protocol.Snapshot
import family.chaos.ui.title
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonElement

/** What a minigame screen can use. */
class GameScope(
    val snapshot: Snapshot,
    /** True while paused or offline. */
    val frozen: Boolean,
    val calm: Boolean,
    val touchBall: Boolean,
    val setTouchBall: (Boolean) -> Unit,
    val say: (String) -> Unit,
    val play: (Sound, Float) -> Unit,
    private val sendJson: (JsonElement) -> Unit,
) {
    fun <A> send(serializer: KSerializer<A>, action: A) = sendJson(Protocol.json.encodeToJsonElement(serializer, action))
    fun device(id: String): DeviceView? = snapshot.devices.find { it.id == id }

    @Composable
    fun label(id: String): String = device(id)?.let { "${it.avatar} ${it.title()}" }.orEmpty()
}

/** The Android side of a minigame: its texts and its screen, found by the minigame's id. */
class GameUi(
    @StringRes val name: Int,
    @StringRes val how: Int,
    /** The ball needs the whole height and must not scroll. */
    val fullScreen: Boolean = false,
    val screen: @Composable GameScope.(JsonElement) -> Unit,
)

val gameUis: Map<String, GameUi> = mapOf(
    "rollingball" to GameUi(R.string.game_rollingball, R.string.how_rollingball, fullScreen = true) { BallScreen(read(BallView.serializer(), it)) },
    "animalchaos" to GameUi(R.string.game_animalchaos, R.string.how_animalchaos) { AnimalScreen(read(AnimalView.serializer(), it)) },
    "orchestra" to GameUi(R.string.game_orchestra, R.string.how_orchestra) { OrchestraScreen(read(OrchestraView.serializer(), it)) },
    "freestyle" to GameUi(R.string.game_freestyle, R.string.how_freestyle) { OrchestraScreen(read(OrchestraView.serializer(), it)) },
)

private fun <V> read(serializer: KSerializer<V>, json: JsonElement): V = Protocol.json.decodeFromJsonElement(serializer, json)
