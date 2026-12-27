package family.chaos.games.animal

import family.chaos.engine.Minigame
import family.chaos.engine.RoundContext
import family.chaos.engine.Step
import family.chaos.protocol.CueKind
import family.chaos.protocol.Difficulty
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonClassDiscriminator
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

enum class Kind { FARM, WILD, SMALL, VEHICLE, THING }

/** Pictures are emoji: every phone already has them, and they need no text. */
enum class Prompt(val picture: String, val kind: Kind) {
    COW("🐮", Kind.FARM), PIG("🐷", Kind.FARM), HORSE("🐴", Kind.FARM), SHEEP("🐑", Kind.FARM),
    ROOSTER("🐓", Kind.FARM), DUCK("🦆", Kind.FARM),
    LION("🦁", Kind.WILD), MONKEY("🐵", Kind.WILD), ELEPHANT("🐘", Kind.WILD), WOLF("🐺", Kind.WILD), OWL("🦉", Kind.WILD),
    DOG("🐶", Kind.SMALL), CAT("🐱", Kind.SMALL), FROG("🐸", Kind.SMALL), BEE("🐝", Kind.SMALL), SNAKE("🐍", Kind.SMALL),
    MOUSE("🐭", Kind.SMALL),
    TRAIN("🚂", Kind.VEHICLE), AMBULANCE("🚑", Kind.VEHICLE), MOTORBIKE("🏍️", Kind.VEHICLE),
    HELICOPTER("🚁", Kind.VEHICLE), TRACTOR("🚜", Kind.VEHICLE), CAR("🚗", Kind.VEHICLE),
    ALARM_CLOCK("⏰", Kind.THING), PHONE("☎️", Kind.THING), BELL("🔔", Kind.THING), DRUM("🥁", Kind.THING),
    TRUMPET("🎺", Kind.THING), BABY("👶", Kind.THING),
}

@Serializable
data class AnimalState(
    val order: List<String>,
    val turn: Int,
    val prompt: Prompt,
    val options: List<Prompt>,
    val used: List<Prompt>,
    /** Wrong pictures tapped, by device. */
    val wrong: Map<String, List<Prompt>> = emptyMap(),
    val solved: List<String> = emptyList(),
    val revealed: Boolean = false,
    /** Stars collected per device, one entry per turn. */
    val earned: Map<String, List<Int>> = emptyMap(),
    val done: Boolean = false,
) {
    val performer: String get() = order[turn]
}

@OptIn(ExperimentalSerializationApi::class)
@Serializable
@JsonClassDiscriminator("k")
sealed interface AnimalAction {
    @Serializable
    @SerialName("guess")
    data class Guess(val turn: Int, val prompt: Prompt) : AnimalAction

    /** The performer would rather have another picture. */
    @Serializable
    @SerialName("other")
    data class OtherPrompt(val turn: Int) : AnimalAction

    /** Ends the guessing, or moves on once the answer is shown. */
    @Serializable
    @SerialName("next")
    data class Next(val turn: Int, val revealed: Boolean) : AnimalAction
}

@Serializable
data class AnimalView(
    val turn: Int,
    val turns: Int,
    val performer: String,
    val performing: Boolean,
    /** Only sent to the performer, or to everybody once revealed. */
    val prompt: Prompt?,
    val options: List<Prompt>,
    val wrong: List<Prompt>,
    val solved: Boolean,
    val solvedCount: Int,
    val guessers: Int,
    val revealed: Boolean,
    val stars: Int?,
)

class AnimalChaos : Minigame<AnimalState, AnimalAction> {
    override val id = "animalchaos"
    override val icon = "🐮"
    override val stateSerializer = AnimalState.serializer()
    override val actionSerializer = AnimalAction.serializer()

    override fun create(context: RoundContext): AnimalState {
        // A practice partner cannot make sounds, so it only guesses.
        val performers = context.active.filterNot { it.bot }.ifEmpty { context.active }.map { it.id }
        val turns = performers.size.coerceIn(MIN_TURNS, MAX_TURNS)
        val offset = context.round * turns
        val order = List(turns) { performers[(it + offset) % performers.size] }
        val prompt = Prompt.entries.random(context.random)
        return AnimalState(order, 0, prompt, options(prompt, context), listOf(prompt))
    }

    private fun options(prompt: Prompt, context: RoundContext): List<Prompt> {
        val others = Prompt.entries.filter { it != prompt }
        val pool = when (context.difficulty) {
            // Easy: one picture per category, so the sounds are far apart.
            Difficulty.EASY -> others.filter { it.kind != prompt.kind }.shuffled(context.random).distinctBy { it.kind }
            Difficulty.NORMAL -> others.shuffled(context.random)
            Difficulty.ADVANCED -> others.shuffled(context.random).sortedBy { it.kind != prompt.kind }
        }
        return (pool.take(3) + prompt).shuffled(context.random)
    }

    private fun withPrompt(state: AnimalState, context: RoundContext): AnimalState {
        val fresh = Prompt.entries.filter { it !in state.used }.ifEmpty { Prompt.entries.filter { it != state.prompt } }
        val prompt = fresh.random(context.random)
        return state.copy(
            prompt = prompt, options = options(prompt, context), used = state.used + prompt,
            wrong = emptyMap(), solved = emptyList(), revealed = false,
        )
    }

    override fun reduce(state: AnimalState, from: String, action: AnimalAction, context: RoundContext): Step<AnimalState> =
        when (action) {
            is AnimalAction.Guess -> guess(state, from, action, context)
            is AnimalAction.OtherPrompt ->
                if (action.turn == state.turn && from == state.performer && !state.revealed && state.solved.isEmpty()) {
                    Step(withPrompt(state, context))
                } else {
                    Step(state)
                }
            is AnimalAction.Next -> when {
                action.turn != state.turn || action.revealed != state.revealed || from != state.performer -> Step(state)
                state.revealed -> Step(nextTurn(state, context))
                else -> Step(reveal(state, context), CueKind.GOOD)
            }
        }

    private fun guess(state: AnimalState, from: String, action: AnimalAction.Guess, context: RoundContext): Step<AnimalState> {
        val wrong = state.wrong[from].orEmpty()
        if (action.turn != state.turn || state.revealed || from == state.performer || from in state.solved ||
            action.prompt !in state.options || action.prompt in wrong
        ) {
            return Step(state)
        }
        if (action.prompt != state.prompt) {
            return Step(state.copy(wrong = state.wrong + (from to wrong + action.prompt)), CueKind.TRY_AGAIN, setOf(from))
        }
        val next = state.copy(solved = state.solved + from)
        return if (everyoneSolved(next, context)) Step(reveal(next, context), CueKind.GOOD) else Step(next, CueKind.GOOD, setOf(from))
    }

    private fun guessers(state: AnimalState, context: RoundContext) = context.active.map { it.id }.filter { it != state.performer }

    private fun everyoneSolved(state: AnimalState, context: RoundContext) =
        guessers(state, context).let { all -> all.isNotEmpty() && all.all { it in state.solved } }

    private fun reveal(state: AnimalState, context: RoundContext): AnimalState {
        val guesses = guessers(state, context).associateWith { id ->
            if (id in state.solved) (3 - state.wrong[id].orEmpty().size).coerceAtLeast(1) else 1
        }
        val performer = if (guesses.isEmpty()) 1 else guesses.values.average().roundToInt()
        val stars = guesses + (state.performer to performer)
        return state.copy(
            revealed = true,
            earned = (state.earned.keys + stars.keys).associateWith { id -> state.earned[id].orEmpty() + listOfNotNull(stars[id]) },
        )
    }

    private fun nextTurn(state: AnimalState, context: RoundContext): AnimalState {
        val next = (state.turn + 1 until state.order.size).firstOrNull { context.isActive(state.order[it]) }
            ?: return state.copy(done = true)
        return withPrompt(state.copy(turn = next), context)
    }

    override fun onPlayersChanged(state: AnimalState, context: RoundContext): AnimalState = when {
        !context.isActive(state.performer) -> nextTurn(state, context)
        !state.revealed && everyoneSolved(state, context) -> reveal(state, context)
        else -> state
    }

    override fun isComplete(state: AnimalState) = state.done

    override fun stars(state: AnimalState, context: RoundContext): Map<String, Int> =
        context.active.associate { player ->
            player.id to (state.earned[player.id]?.takeIf { it.isNotEmpty() }?.average()?.roundToInt() ?: 1)
        }

    override fun view(state: AnimalState, viewer: String, context: RoundContext): JsonElement {
        val performing = viewer == state.performer
        val guessers = guessers(state, context)
        return Json.encodeToJsonElement(
            AnimalView.serializer(),
            AnimalView(
                turn = state.turn,
                turns = state.order.size,
                performer = state.performer,
                performing = performing,
                prompt = state.prompt.takeIf { performing || state.revealed },
                options = state.options,
                wrong = state.wrong[viewer].orEmpty(),
                solved = viewer in state.solved,
                solvedCount = guessers.count { it in state.solved },
                guessers = guessers.size,
                revealed = state.revealed,
                stars = if (state.revealed) state.earned[viewer]?.lastOrNull() else null,
            ),
        )
    }

    override fun botAction(state: AnimalState, bot: String, context: RoundContext): AnimalAction? = when {
        state.revealed || bot in state.solved || bot == state.performer -> null
        // Slow on purpose: the person practising should get to make the sound first.
        context.random.nextInt(6) > 0 -> null
        else -> AnimalAction.Guess(state.turn, state.options.filter { it !in state.wrong[bot].orEmpty() }.random(context.random))
    }

    private companion object {
        const val MIN_TURNS = 2
        const val MAX_TURNS = 6
    }
}
