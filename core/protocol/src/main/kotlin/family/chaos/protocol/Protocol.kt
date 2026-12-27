package family.chaos.protocol

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonClassDiscriminator
import kotlinx.serialization.json.JsonElement

object Protocol {
    /** Raise this whenever a message changes in a way older apps cannot read. */
    const val VERSION = 1
    const val PORT = 8787
    const val SERVICE_TYPE = "_familychaos._tcp."
    const val MAX_MESSAGE_BYTES = 16 * 1024
    const val HEARTBEAT_MS = 4_000L
    const val TIMEOUT_MS = 12_000L

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun encode(message: ClientMessage): String = json.encodeToString(ClientMessage.serializer(), message)
    fun encode(message: ServerMessage): String = json.encodeToString(ServerMessage.serializer(), message)

    /** Returns null for anything that is too long or is not a known message. */
    fun decodeClient(text: String): ClientMessage? = decode(text) { json.decodeFromString(ClientMessage.serializer(), it) }
    fun decodeServer(text: String): ServerMessage? =
        try {
            json.decodeFromString(ServerMessage.serializer(), text)
        } catch (_: IllegalArgumentException) {
            null
        }

    private fun <T> decode(text: String, parse: (String) -> T): T? {
        if (text.length > MAX_MESSAGE_BYTES) return null
        return try {
            parse(text)
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}

@OptIn(ExperimentalSerializationApi::class)
@Serializable
@JsonClassDiscriminator("t")
sealed interface ClientMessage {
    /** First message on every connection. [sessionId], [deviceId] and [token] are set when coming back. */
    @Serializable
    @SerialName("hello")
    data class Hello(
        val version: Int,
        val sessionId: String? = null,
        val deviceId: String? = null,
        val token: String? = null,
    ) : ClientMessage

    @Serializable
    @SerialName("profile")
    data class Profile(val seq: Long, val name: String, val avatar: String, val players: Int) : ClientMessage

    @Serializable
    @SerialName("ready")
    data class Ready(val seq: Long, val ready: Boolean) : ClientMessage

    /** [stage] names the round the action belongs to, so late actions cannot leak into the next round. */
    @Serializable
    @SerialName("action")
    data class Action(val seq: Long, val stage: Int, val action: JsonElement) : ClientMessage

    @Serializable
    @SerialName("ping")
    data class Ping(val time: Long) : ClientMessage

    @Serializable
    @SerialName("leave")
    data object Leave : ClientMessage
}

@OptIn(ExperimentalSerializationApi::class)
@Serializable
@JsonClassDiscriminator("t")
sealed interface ServerMessage {
    @Serializable
    @SerialName("welcome")
    data class Welcome(
        val sessionId: String,
        val deviceId: String,
        val token: String,
        val lastSeq: Long,
    ) : ServerMessage

    @Serializable
    @SerialName("snapshot")
    data class State(val snapshot: Snapshot) : ServerMessage

    @Serializable
    @SerialName("pong")
    data class Pong(val time: Long) : ServerMessage

    @Serializable
    @SerialName("rejected")
    data class Rejected(val reason: RejectReason) : ServerMessage
}

@Serializable
enum class RejectReason { VERSION, FULL, REMOVED, CLOSED, INVALID }

@Serializable
enum class Phase { LOBBY, INTRO, PLAYING, RESULT, FINAL }

@Serializable
enum class GameMode { COOPERATIVE, TEAMS, CHAOS }

@Serializable
enum class Difficulty { EASY, NORMAL, ADVANCED }

@Serializable
enum class PauseReason { HOST, HOST_AWAY }

@Serializable
enum class Achievement { ANIMAL_EXPERTS, BALL_MASTERS, FAMILY_ORCHESTRA, PERFECT_TEAMWORK, EVERYONE_PARTICIPATED }

@Serializable
data class GameConfig(
    val mode: GameMode = GameMode.COOPERATIVE,
    val rounds: Int = 3,
    val games: List<String> = emptyList(),
    val difficulty: Difficulty = Difficulty.EASY,
)

@Serializable
data class DeviceView(
    val id: String,
    val name: String,
    val avatar: String,
    val players: Int,
    val ready: Boolean,
    val connected: Boolean,
    val host: Boolean,
    val bot: Boolean,
    val stars: Int,
)

/** One sound or vibration cue. A device plays it once, when [id] changes. */
@Serializable
data class Cue(val id: Int, val kind: CueKind)

@Serializable
enum class CueKind { GOOD, TRY_AGAIN, TRANSFER, CELEBRATE }

/** Everything one device needs to draw its screen. The host sends a full one after every change. */
@Serializable
data class Snapshot(
    val rev: Long,
    val phase: Phase,
    val paused: PauseReason? = null,
    val you: String,
    val devices: List<DeviceView>,
    val config: GameConfig,
    val round: Int = 0,
    val gameId: String? = null,
    val stage: Int = 0,
    /** Whose turn it is on this device, starting at 1, when several people share it. */
    val person: Int = 1,
    val game: JsonElement? = null,
    /** Stars earned in the round that just ended, by device id. */
    val roundStars: Map<String, Int>? = null,
    val totalStars: Int = 0,
    val achievements: List<Achievement> = emptyList(),
    val cue: Cue? = null,
)

/** Public answer of the host's /info address, used to recognise a game before joining. */
@Serializable
data class HostInfo(val app: String = "family-chaos", val version: Int, val name: String)

object Avatars {
    val all = listOf(
        "🦊", "🐻", "🐼", "🐰", "🐨", "🐯", "🐧", "🐢", "🐙", "🦋",
        "🐳", "🐬", "🐞", "🐿️", "🐹", "🦀", "🐥", "🦄", "🐌", "🐠",
    )
}
