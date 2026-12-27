package family.chaos.games.orchestra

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

enum class Instrument { DRUM, PIANO, BELL, TAMBOURINE, XYLOPHONE, TRIANGLE }

enum class Part { DEMO, PLAY, CHEER, DONE }

@Serializable
data class OrchestraState(
    val seats: Map<String, List<Instrument>>,
    val melody: List<Instrument>,
    val lengths: List<Int>,
    val level: Int = 0,
    val part: Part = Part.DEMO,
    /** Position in the demonstration (-1 before the first note) or in the replay. */
    val position: Int = -1,
    val nextAt: Long,
    val hint: Boolean = false,
    val mistakes: Int = 0,
) {
    val length: Int get() = lengths[level]
}

@OptIn(ExperimentalSerializationApi::class)
@Serializable
@JsonClassDiscriminator("k")
sealed interface OrchestraAction {
    @Serializable
    @SerialName("play")
    data class Play(val instrument: Instrument) : OrchestraAction

    @Serializable
    @SerialName("listen")
    data object ListenAgain : OrchestraAction

    /** Ends free play. */
    @Serializable
    @SerialName("finish")
    data object Finish : OrchestraAction
}

@Serializable
data class OrchestraView(
    val freestyle: Boolean,
    val mine: List<Instrument>,
    val part: Part,
    val level: Int,
    val levels: Int,
    val position: Int,
    val length: Int,
    /** Instrument sounding now in the demonstration; its owner plays the sound. */
    val sounding: Instrument? = null,
    /** Instrument that should be played next, when the difficulty shows it. */
    val next: Instrument? = null,
    /** Notes of the melody that are already visible to everybody. */
    val notes: List<Instrument?> = emptyList(),
)

private fun seats(context: RoundContext): Map<String, List<Instrument>> {
    val ids = context.active.map { it.id }.ifEmpty { return emptyMap() }
    val all = Instrument.entries
    // Shift by round, so nobody keeps the same instrument all evening.
    return ids.mapIndexed { seat, id ->
        id to if (ids.size >= all.size) {
            listOf(all[(seat + context.round) % all.size])
        } else {
            all.indices.filter { it % ids.size == (seat + context.round) % ids.size }.map { all[it] }
        }
    }.toMap()
}

/** Listen to a short melody, then play it back together. */
class Orchestra : Minigame<OrchestraState, OrchestraAction> {
    override val id = "orchestra"
    override val icon = "🎶"
    override val stateSerializer = OrchestraState.serializer()
    override val actionSerializer = OrchestraAction.serializer()

    override fun create(context: RoundContext): OrchestraState {
        val lengths = when (context.difficulty) {
            Difficulty.EASY -> listOf(3, 4, 5)
            Difficulty.NORMAL -> listOf(4, 5, 6)
            Difficulty.ADVANCED -> listOf(4, 6, 8)
        }
        val seats = seats(context)
        val available = seats.values.flatten().distinct()
        // Walk through all instruments first, so every device gets a note.
        val melody = mutableListOf<Instrument>()
        while (melody.size < lengths.last()) {
            val pass = available.shuffled(context.random)
            melody += if (pass.first() == melody.lastOrNull()) pass.reversed() else pass
        }
        return OrchestraState(seats, melody.take(lengths.last()), lengths, nextAt = context.now + DEMO_LEAD_MS)
    }

    override fun reduce(state: OrchestraState, from: String, action: OrchestraAction, context: RoundContext): Step<OrchestraState> =
        when (action) {
            is OrchestraAction.Play -> play(state, from, action.instrument, context)
            OrchestraAction.ListenAgain ->
                if (state.part == Part.PLAY && from in state.seats) Step(demo(state, context)) else Step(state)
            OrchestraAction.Finish -> Step(state)
        }

    private fun demo(state: OrchestraState, context: RoundContext) =
        state.copy(part = Part.DEMO, position = -1, nextAt = context.now + DEMO_LEAD_MS, hint = false)

    private fun play(state: OrchestraState, from: String, instrument: Instrument, context: RoundContext): Step<OrchestraState> {
        if (state.part != Part.PLAY || instrument !in state.seats[from].orEmpty()) return Step(state)
        if (instrument != state.melody[state.position]) {
            return when (context.difficulty) {
                // Trying out sounds is fine here.
                Difficulty.EASY -> Step(state)
                Difficulty.NORMAL -> Step(state.copy(hint = true, mistakes = state.mistakes + 1))
                Difficulty.ADVANCED ->
                    Step(demo(state, context).copy(mistakes = state.mistakes + 1), CueKind.TRY_AGAIN)
            }
        }
        val position = state.position + 1
        return if (position < state.length) {
            Step(state.copy(position = position, hint = false, nextAt = context.now + HINT_AFTER_MS))
        } else {
            Step(state.copy(part = Part.CHEER, position = position, nextAt = context.now + CHEER_MS), CueKind.GOOD)
        }
    }

    override fun tick(state: OrchestraState, context: RoundContext): Step<OrchestraState> {
        if (context.now < state.nextAt) return Step(state)
        return Step(
            when (state.part) {
                Part.DEMO ->
                    if (state.position + 1 < state.length) {
                        state.copy(position = state.position + 1, nextAt = context.now + DEMO_STEP_MS)
                    } else {
                        state.copy(part = Part.PLAY, position = 0, nextAt = context.now + HINT_AFTER_MS)
                    }
                Part.PLAY -> if (context.difficulty == Difficulty.NORMAL) state.copy(hint = true) else state
                Part.CHEER ->
                    if (state.level + 1 < state.lengths.size) {
                        demo(state.copy(level = state.level + 1), context)
                    } else {
                        state.copy(part = Part.DONE)
                    }
                Part.DONE -> state
            },
        )
    }

    /** Instruments nobody holds any more go to the device with the fewest. Late joiners share one. */
    override fun onPlayersChanged(state: OrchestraState, context: RoundContext): OrchestraState {
        val active = context.active.map { it.id }.ifEmpty { return state }
        val seats = active.associateWith { state.seats[it].orEmpty() }.toMutableMap()
        for (instrument in state.melody.distinct().filter { i -> seats.values.none { i in it } }) {
            val id = active.minBy { seats.getValue(it).size }
            seats[id] = seats.getValue(id) + instrument
        }
        for (id in active.filter { seats.getValue(it).isEmpty() }) {
            seats[id] = listOf(state.melody[active.indexOf(id) % state.melody.size])
        }
        // Keep the seat of somebody who is only briefly gone.
        return state.copy(seats = state.seats.filterKeys { k -> k !in active && context.players.any { it.id == k } } + seats)
    }

    override fun isComplete(state: OrchestraState) = state.part == Part.DONE

    override fun stars(state: OrchestraState, context: RoundContext): Map<String, Int> {
        val stars = when {
            state.part != Part.DONE -> if (state.level > 0) 2 else 1
            context.difficulty == Difficulty.EASY || state.mistakes <= FREE_MISTAKES -> 3
            else -> 2
        }
        return context.active.associate { it.id to stars }
    }

    override fun view(state: OrchestraState, viewer: String, context: RoundContext): JsonElement {
        val showNext = context.difficulty == Difficulty.EASY || state.hint
        val seen = when (state.part) {
            Part.DEMO -> state.position + 1
            Part.PLAY, Part.CHEER, Part.DONE -> state.position
        }
        return Json.encodeToJsonElement(
            OrchestraView.serializer(),
            OrchestraView(
                freestyle = false,
                mine = state.seats[viewer].orEmpty(),
                part = state.part,
                level = state.level,
                levels = state.lengths.size,
                position = state.position,
                length = state.length,
                sounding = if (state.part == Part.DEMO) state.melody.getOrNull(state.position) else null,
                next = if (state.part == Part.PLAY && showNext) state.melody[state.position] else null,
                notes = List(state.length) { if (it < seen) state.melody[it] else null },
            ),
        )
    }

    override fun botAction(state: OrchestraState, bot: String, context: RoundContext): OrchestraAction? =
        state.melody.getOrNull(state.position)
            ?.takeIf { state.part == Part.PLAY && it in state.seats[bot].orEmpty() }
            ?.let { OrchestraAction.Play(it) }

    private companion object {
        const val DEMO_LEAD_MS = 1_500L
        const val DEMO_STEP_MS = 900L
        const val HINT_AFTER_MS = 6_000L
        const val CHEER_MS = 1_800L
        const val FREE_MISTAKES = 3
    }
}

@Serializable
data class FreestyleState(val seats: Map<String, List<Instrument>>, val done: Boolean = false)

/** No goal and no melody: everybody plays along until somebody ends it. */
class Freestyle : Minigame<FreestyleState, OrchestraAction> {
    override val id = "freestyle"
    override val icon = "🥁"
    override val minDevices = 1
    override val stateSerializer = FreestyleState.serializer()
    override val actionSerializer = OrchestraAction.serializer()

    override fun create(context: RoundContext) = FreestyleState(seats(context))

    override fun reduce(state: FreestyleState, from: String, action: OrchestraAction, context: RoundContext) =
        Step(if (action == OrchestraAction.Finish) state.copy(done = true) else state)

    override fun onPlayersChanged(state: FreestyleState, context: RoundContext) =
        state.copy(seats = seats(context) + state.seats)

    override fun isComplete(state: FreestyleState) = state.done

    override fun stars(state: FreestyleState, context: RoundContext) = context.active.associate { it.id to 3 }

    override fun view(state: FreestyleState, viewer: String, context: RoundContext): JsonElement =
        Json.encodeToJsonElement(
            OrchestraView.serializer(),
            OrchestraView(
                freestyle = true, mine = state.seats[viewer].orEmpty(), part = Part.PLAY,
                level = 0, levels = 0, position = 0, length = 0,
            ),
        )
}
