package family.chaos.games.ball

import family.chaos.protocol.Difficulty
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.random.Random

class CourseTest {
    private val cell = 0.1f

    /** Flood fill for the ball's centre, treating the sweep of every mover as solid only where it always is. */
    private fun reachable(section: Section, gates: List<Box>): Boolean {
        val columns = (WIDTH / cell).toInt()
        val rows = (HEIGHT / cell).toInt()
        fun free(c: Int, r: Int): Boolean {
            val x = c * cell
            val y = r * cell
            if (x < section.radius || x > WIDTH - section.radius || y < section.radius || y > HEIGHT - section.radius) return false
            return (section.walls + gates).none {
                hypot(x - x.coerceIn(it.x, it.x + it.w), y - y.coerceIn(it.y, it.y + it.h)) < section.radius
            }
        }
        val seen = HashSet<Int>()
        val queue = ArrayDeque(listOf((section.startX / cell).toInt() to (section.startY / cell).toInt()))
        while (queue.isNotEmpty()) {
            val (c, r) = queue.removeFirst()
            if (!free(c, r) || !seen.add(r * columns + c)) continue
            if (hypot(c * cell - section.exitX, r * cell - section.exitY) < section.exitRadius) return true
            if (r < rows) queue += c to r + 1
            if (r > 0) queue += c to r - 1
            if (c < columns) queue += c + 1 to r
            if (c > 0) queue += c - 1 to r
        }
        return false
    }

    @Test
    fun `every section can be solved and every gate really closes it`() {
        for (difficulty in Difficulty.entries) repeat(40) { seed ->
            val section = Course.section(difficulty, Random(seed))
            assertTrue("$difficulty $seed", reachable(section, emptyList()))
            section.gateSlots.forEach { assertFalse("$difficulty $seed", reachable(section, listOf(it))) }
        }
    }

    @Test
    fun `movers always leave room to pass on one side`() {
        repeat(40) { seed ->
            val section = Course.section(Difficulty.ADVANCED, Random(seed))
            for (mover in section.movers) for (t in 0L..mover.periodMs step 50) {
                val box = mover.at(t)
                assertTrue(maxOf(box.x, WIDTH - box.x - box.w) > section.radius * 2)
                assertTrue(minOf(box.x, WIDTH - box.x - box.w) > section.radius * 2)
            }
        }
    }

    /** Steers like a person: aim for the gap, then the exit. Proves the physics lets the ball through. */
    @Test
    fun `ball can be steered to the exit by drag and by tilt`() {
        for (difficulty in Difficulty.entries) for (tilt in listOf(false, true)) repeat(10) { seed ->
            val section = Course.section(difficulty, Random(seed))
            val ball = BallPhysics(section)
            var frames = 0
            while (!ball.atExit && frames < 60 * 120) {
                val gap = section.gateSlots.firstOrNull { it.y + it.h + section.radius > ball.y }
                val targetX = gap?.let { it.x + it.w / 2 } ?: section.exitX
                val aligned = kotlin.math.abs(targetX - ball.x) < 0.4f
                val targetY = if (gap == null) section.exitY else if (aligned) gap.y + 2f else gap.y - section.radius - 0.4f
                if (tilt) {
                    ball.tilt(1 / 60f, ((targetX - ball.x) * 2).coerceIn(-3f, 3f), ((targetY - ball.y) * 2).coerceIn(-3f, 3f), emptyList())
                } else {
                    ball.drag(1 / 60f, targetX, targetY, emptyList())
                }
                assertTrue(ball.x in 0f..WIDTH && ball.y in 0f..HEIGHT)
                frames++
            }
            assertTrue("$difficulty tilt=$tilt seed=$seed stuck at ${ball.x},${ball.y}", ball.atExit)
        }
    }

    @Test
    fun `closed gate holds even at full speed`() {
        val section = Course.section(Difficulty.ADVANCED, Random(1))
        val gate = section.gateSlots.first()
        val ball = BallPhysics(section)
        repeat(600) { ball.drag(1 / 60f, gate.x + gate.w / 2, 15f, listOf(gate)) }
        assertTrue(ball.y < gate.y)
    }
}
