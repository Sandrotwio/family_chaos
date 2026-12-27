package family.chaos.engine

import family.chaos.protocol.CueKind
import family.chaos.protocol.Difficulty
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonElement
import kotlin.random.Random

/** Optional hardware. Every minigame must stay playable without it. */
enum class Capability { MOTION }

data class Player(val id: String, val connected: Boolean = true, val bot: Boolean = false)

/** What a minigame may know about the session. It never sees sockets or screens. */
data class RoundContext(
    val players: List<Player>,
    val difficulty: Difficulty,
    val round: Int,
    /** Played milliseconds. Stands still while the game is paused. */
    val now: Long,
    val random: Random,
) {
    val active: List<Player> get() = players.filter { it.connected }
    fun isActive(id: String) = players.any { it.id == id && it.connected }
}

/** Result of an action. Return the unchanged state to ignore an action. */
data class Step<S>(val state: S, val cue: CueKind? = null, val cueFor: Set<String>? = null)

/**
 * Contract for a minigame: pure rules, no Android and no networking.
 *
 * [S] is the full state, known only to the host. [A] is what a device may send.
 * [view] decides what a device gets to see, so answers are never sent to people who should guess.
 *
 * Name, instructions and screen live in the clients and are looked up by [id]; see ADDING_MINIGAMES.md.
 */
interface Minigame<S : Any, A : Any> {
    val id: String
    val icon: String
    val minDevices: Int get() = 2
    val maxDevices: Int get() = 20
    val optionalCapabilities: Set<Capability> get() = emptySet()

    val stateSerializer: KSerializer<S>
    val actionSerializer: KSerializer<A>

    fun create(context: RoundContext): S
    fun reduce(state: S, from: String, action: A, context: RoundContext): Step<S>

    /** Called several times a second. Used for timed steps only, never to punish slow players. */
    fun tick(state: S, context: RoundContext): Step<S> = Step(state)

    /** A device left or came back. The round must stay finishable. */
    fun onPlayersChanged(state: S, context: RoundContext): S = state

    fun isComplete(state: S): Boolean

    /** Stars from 1 to 3 per device. Also called for skipped rounds. */
    fun stars(state: S, context: RoundContext): Map<String, Int>

    /** JSON the screen of [viewer] is drawn from. */
    fun view(state: S, viewer: String, context: RoundContext): JsonElement

    /** What a practice partner would do now, or null to wait. Asked about once per second. */
    fun botAction(state: S, bot: String, context: RoundContext): A? = null
}

class MinigameRegistry(games: List<Minigame<*, *>>) {
    private val byId = games.associateBy { it.id }
    val all: List<Minigame<*, *>> = games

    init {
        require(byId.size == games.size) { "Two minigames share the same id" }
        games.forEach { require(it.minDevices in 1..it.maxDevices) { "Bad device range in ${it.id}" } }
    }

    operator fun get(id: String): Minigame<*, *>? = byId[id]
    fun playable(devices: Int): List<Minigame<*, *>> = all.filter { devices in it.minDevices..it.maxDevices }
}
