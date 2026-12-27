package family.chaos.games.ball

import family.chaos.engine.Player
import family.chaos.engine.RoundContext
import family.chaos.protocol.Difficulty
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class RollingBallTest {
    private val game = RollingBall()
    private fun context(now: Long, vararg ids: String, gone: Set<String> = emptySet()) =
        RoundContext(ids.map { Player(it, it !in gone) }, Difficulty.EASY, 0, now, Random(3))

    private fun BallState.openAll(c: RoundContext) =
        gates.foldIndexed(this) { i, s, g -> game.reduce(s, g.helper, BallAction.TapGate(index, i), c).state }

    @Test
    fun `ball passes through every device and finishes`() {
        val ids = arrayOf("a", "b", "c", "d")
        var state = game.create(context(0, *ids))
        ids.forEachIndexed { i, id ->
            val c = context(1000L * (i + 1), *ids)
            assertEquals(id, state.route[state.index])
            state = state.openAll(c)
            state = game.reduce(state, id, BallAction.Exit(i), c).state
        }
        assertTrue(game.isComplete(state))
        assertEquals(mapOf("a" to 3, "b" to 3, "c" to 3, "d" to 3), game.stars(state, context(9000, *ids)))
    }

    @Test
    fun `duplicate, foreign and early transfers are ignored`() {
        val c = context(1000, "a", "b", "c", "d")
        val start = game.create(context(0, "a", "b", "c", "d"))
        assertEquals("gates still closed", start, game.reduce(start, "a", BallAction.Exit(0), c).state)
        val open = start.openAll(c)
        assertEquals("not the owner", open, game.reduce(open, "b", BallAction.Exit(0), c).state)
        assertEquals("too early", open, game.reduce(open, "a", BallAction.Exit(0), context(100, "a", "b", "c", "d")).state)
        val moved = game.reduce(open, "a", BallAction.Exit(0), c).state
        assertEquals(1, moved.index)
        assertEquals("sent twice", moved, game.reduce(moved, "a", BallAction.Exit(0), context(5000, "a", "b", "c", "d")).state)
    }

    @Test
    fun `only the helper opens a gate`() {
        val c = context(0, "a", "b", "c", "d")
        val state = game.create(c)
        val stranger = listOf("a", "b", "c", "d").first { it != state.gates[0].helper }
        assertEquals(state, game.reduce(state, stranger, BallAction.TapGate(0, 0), c).state)
    }

    @Test
    fun `ball moves on when its owner leaves, and a missing helper's gate opens`() {
        val state = game.create(context(0, "a", "b", "c", "d"))
        val gone = game.onPlayersChanged(state, context(10, "a", "b", "c", "d", gone = setOf("a")))
        assertEquals("b", gone.route[gone.index])
        val helper = state.gates[0].helper
        val opened = game.onPlayersChanged(state, context(10, "a", "b", "c", "d", gone = setOf(helper)))
        assertEquals(0, opened.gates[0].taps)
    }

    @Test
    fun `only the owner receives the section`() {
        val c = context(0, "a", "b")
        val state = game.create(c)
        fun view(id: String) = kotlinx.serialization.json.Json.decodeFromJsonElement(BallView.serializer(), game.view(state, id, c))
        assertTrue(view("a").section != null)
        assertNull(view("b").section)
    }
}
