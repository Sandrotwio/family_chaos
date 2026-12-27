package family.chaos.games.ball

import family.chaos.engine.Capability
import family.chaos.engine.Minigame
import family.chaos.engine.RoundContext
import family.chaos.engine.Step
import family.chaos.protocol.CueKind
import family.chaos.protocol.Difficulty
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonClassDiscriminator
import kotlinx.serialization.json.JsonElement

/** Closed while [taps] is above zero. [helper] is the waiting device that can open it. */
@Serializable
data class Gate(val box: Box, val helper: String, val taps: Int)

@Serializable
data class BallState(
    /** Device per section, in the order the ball travels. */
    val route: List<String>,
    val index: Int = 0,
    val section: Section,
    val gates: List<Gate>,
    val sectionSince: Long,
    val startedAt: Long,
    val finishedAt: Long? = null,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
@JsonClassDiscriminator("k")
sealed interface BallAction {
    /** The ball reached the exit of section [index]. Safe to send again until the ball has moved on. */
    @Serializable
    @SerialName("exit")
    data class Exit(val index: Int) : BallAction

    @Serializable
    @SerialName("tap")
    data class TapGate(val index: Int, val gate: Int) : BallAction
}

@Serializable
data class BallView(
    val index: Int,
    val route: List<String>,
    val owner: String,
    val mine: Boolean,
    /** Sent to the owner only. */
    val section: Section? = null,
    val gates: List<Gate> = emptyList(),
    val last: Boolean,
    /** Seconds since the start, for the optional time challenge. */
    val seconds: Int? = null,
)

class RollingBall : Minigame<BallState, BallAction> {
    override val id = "rollingball"
    override val icon = "🎱"
    override val optionalCapabilities = setOf(Capability.MOTION)
    override val stateSerializer = BallState.serializer()
    override val actionSerializer = BallAction.serializer()

    override fun create(context: RoundContext): BallState {
        val ids = context.active.map { it.id }
        val shifted = List(ids.size) { ids[(it + context.round) % ids.size] }
        // With very few phones the ball goes round twice, otherwise the game is over too soon.
        val route = if (ids.size <= SMALL_GROUP) shifted + shifted else shifted
        return enter(BallState(route, 0, EMPTY, emptyList(), context.now, context.now), 0, context)
    }

    private fun enter(state: BallState, index: Int, context: RoundContext): BallState {
        val section = Course.section(context.difficulty, context.random)
        val owner = state.route[index]
        val waiting = context.active.map { it.id }.filter { it != owner }
        val taps = when (context.difficulty) {
            Difficulty.EASY -> 1
            Difficulty.NORMAL -> 3
            Difficulty.ADVANCED -> 5
        }
        // Rotate through the waiting devices, so in big groups everybody gets to help.
        val gates = if (waiting.isEmpty()) emptyList() else section.gateSlots.mapIndexed { i, box ->
            Gate(box, waiting[(index * section.gateSlots.size + i) % waiting.size], taps)
        }
        return state.copy(index = index, section = section, gates = gates, sectionSince = context.now)
    }

    override fun reduce(state: BallState, from: String, action: BallAction, context: RoundContext): Step<BallState> {
        if (state.finishedAt != null) return Step(state)
        return when (action) {
            is BallAction.Exit -> {
                val valid = action.index == state.index && from == state.route[state.index] &&
                    state.gates.all { it.taps == 0 } && context.now - state.sectionSince >= MIN_SECTION_MS
                if (valid) moveOn(state, context) else Step(state)
            }
            is BallAction.TapGate -> {
                val gate = state.gates.getOrNull(action.gate)
                if (action.index != state.index || gate == null || gate.helper != from || gate.taps == 0) {
                    Step(state)
                } else {
                    val opened = gate.copy(taps = gate.taps - 1)
                    val next = state.copy(gates = state.gates.toMutableList().also { it[action.gate] = opened })
                    if (opened.taps == 0) Step(next, CueKind.GOOD, setOf(from, state.route[state.index])) else Step(next)
                }
            }
        }
    }

    private fun moveOn(state: BallState, context: RoundContext): Step<BallState> {
        val next = (state.index + 1 until state.route.size).firstOrNull { context.isActive(state.route[it]) }
            ?: return Step(state.copy(finishedAt = context.now))
        return Step(enter(state, next, context), CueKind.TRANSFER)
    }

    override fun onPlayersChanged(state: BallState, context: RoundContext): BallState {
        if (state.finishedAt != null || context.active.isEmpty()) return state
        val owner = state.route[state.index]
        if (!context.isActive(owner)) return moveOn(state, context).state
        // Gates of a device that left open by themselves.
        return state.copy(gates = state.gates.map { if (context.isActive(it.helper)) it else it.copy(taps = 0) })
    }

    override fun isComplete(state: BallState) = state.finishedAt != null

    override fun stars(state: BallState, context: RoundContext): Map<String, Int> {
        val stars = if (state.finishedAt != null) 3 else if (state.index > 0) 2 else 1
        return context.active.associate { it.id to stars }
    }

    override fun view(state: BallState, viewer: String, context: RoundContext): JsonElement {
        val owner = state.route[state.index]
        return Json.encodeToJsonElement(
            BallView.serializer(),
            BallView(
                index = state.index,
                route = state.route,
                owner = owner,
                mine = owner == viewer,
                section = state.section.takeIf { owner == viewer },
                gates = state.gates,
                last = (state.index + 1 until state.route.size).none { context.isActive(state.route[it]) },
                seconds = if (context.difficulty == Difficulty.ADVANCED) ((context.now - state.startedAt) / 1000).toInt() else null,
            ),
        )
    }

    override fun botAction(state: BallState, bot: String, context: RoundContext): BallAction? {
        val gate = state.gates.indexOfFirst { it.helper == bot && it.taps > 0 }
        return when {
            gate >= 0 -> BallAction.TapGate(state.index, gate)
            state.route[state.index] == bot && state.gates.all { it.taps == 0 } && context.now - state.sectionSince > BOT_SECTION_MS ->
                BallAction.Exit(state.index)
            else -> null
        }
    }

    private companion object {
        const val SMALL_GROUP = 3
        const val MIN_SECTION_MS = 400L
        const val BOT_SECTION_MS = 3_000L
        val EMPTY = Section(0f, 0f, 1f, 1f, 0f, 0f, 1f, emptyList(), emptyList(), emptyList())
    }
}
