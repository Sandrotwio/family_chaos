package family.chaos.games.ball

import family.chaos.protocol.Difficulty
import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** Axis-aligned box in course units. A section is [WIDTH] x [HEIGHT] units, with y pointing down. */
@Serializable
data class Box(val x: Float, val y: Float, val w: Float, val h: Float)

/** A block sliding left and right by [reach] around its resting place. */
@Serializable
data class Mover(val box: Box, val reach: Float, val periodMs: Long) {
    fun at(timeMs: Long): Box =
        box.copy(x = box.x + reach * sin(2 * PI * (timeMs % periodMs) / periodMs).toFloat())
}

@Serializable
data class Section(
    val startX: Float,
    val startY: Float,
    val radius: Float,
    val maxSpeed: Float,
    val exitX: Float,
    val exitY: Float,
    val exitRadius: Float,
    val walls: List<Box>,
    val movers: List<Mover>,
    /** Places a gate can close; each one blocks the whole way. */
    val gateSlots: List<Box>,
)

const val WIDTH = 10f
const val HEIGHT = 16f

/**
 * Builds a section from shelves that each leave one gap, alternating sides.
 * Every gap is wider than the ball, so there is always a way through; CourseTest checks this.
 */
object Course {
    private const val THICK = 0.5f

    fun section(difficulty: Difficulty, random: Random): Section {
        val radius = when (difficulty) {
            Difficulty.EASY -> 0.8f
            Difficulty.NORMAL -> 0.55f
            Difficulty.ADVANCED -> 0.5f
        }
        val gap = when (difficulty) {
            Difficulty.EASY -> 4.5f
            Difficulty.NORMAL -> 3f
            Difficulty.ADVANCED -> 2.4f
        }
        val shelves = if (difficulty == Difficulty.EASY) 2 else 3
        val spacing = HEIGHT / (shelves + 1)
        var left = random.nextBoolean()
        val startLeft = !left

        val walls = mutableListOf<Box>()
        val gates = mutableListOf<Box>()
        val movers = mutableListOf<Mover>()
        for (i in 1..shelves) {
            val y = spacing * i
            val inset = random.nextFloat() * 1.2f
            val gapX = if (left) inset else WIDTH - gap - inset
            if (gapX > 0.05f) walls += Box(0f, y, gapX, THICK)
            if (gapX + gap < WIDTH - 0.05f) walls += Box(gapX + gap, y, WIDTH - gapX - gap, THICK)
            gates += Box(gapX, y, gap, THICK)
            left = !left
            if (i < shelves) {
                val middle = y + spacing / 2
                when (difficulty) {
                    Difficulty.EASY -> Unit
                    Difficulty.NORMAL -> walls += Box(4.4f + random.nextFloat() * 0.6f - 0.3f, middle - 0.1f, 1.2f, 0.7f)
                    Difficulty.ADVANCED -> movers += Mover(Box(4.25f, middle - 0.15f, 1.5f, 0.8f), 2f, 3_000L + random.nextLong(1_500))
                }
            }
        }
        return Section(
            startX = if (startLeft) 2f else WIDTH - 2f,
            startY = 1.5f,
            radius = radius,
            maxSpeed = when (difficulty) {
                Difficulty.EASY -> 6f
                Difficulty.NORMAL -> 9f
                Difficulty.ADVANCED -> 12f
            },
            // The last gap opens on the other side of where the exit lies.
            exitX = if (left) 2f else WIDTH - 2f,
            exitY = HEIGHT - 1.4f,
            exitRadius = 1.2f,
            walls = walls,
            movers = movers,
            gateSlots = gates,
        )
    }
}
