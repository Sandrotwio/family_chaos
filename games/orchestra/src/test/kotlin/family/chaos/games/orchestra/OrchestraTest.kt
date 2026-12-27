package family.chaos.games.orchestra

import family.chaos.engine.Player
import family.chaos.engine.RoundContext
import family.chaos.protocol.Difficulty
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class OrchestraTest {
    private val game = Orchestra()
    private fun context(now: Long, difficulty: Difficulty, ids: List<String>) =
        RoundContext(ids.map { Player(it) }, difficulty, 0, now, Random(5))

    private fun OrchestraState.untilPlay(c: (Long) -> RoundContext): OrchestraState {
        var s = this
        var guard = 0
        while (s.part != Part.PLAY) { s = game.tick(s, c(s.nextAt)).state; check(guard++ < 50) }
        return s
    }

    private fun owner(s: OrchestraState, i: Instrument) = s.seats.entries.first { i in it.value }.key

    @Test
    fun `whole melody can be played by any group size on every difficulty`() {
        for (difficulty in Difficulty.entries) for (size in listOf(1, 2, 3, 5, 6, 9, 20)) {
            val ids = List(size) { "p$it" }
            val c = { now: Long -> context(now, difficulty, ids) }
            var s = game.create(c(0))
            assertTrue(s.seats.values.all { it.isNotEmpty() })
            repeat(s.lengths.size) {
                s = s.untilPlay(c)
                repeat(s.length) { i -> s = game.reduce(s, owner(s, s.melody[i]), OrchestraAction.Play(s.melody[i]), c(s.nextAt)).state }
                assertEquals(Part.CHEER, s.part)
                s = game.tick(s, c(s.nextAt)).state
            }
            assertTrue(game.isComplete(s))
            assertEquals(setOf(3), game.stars(s, c(0)).values.toSet())
        }
    }

    @Test
    fun `wrong notes are free on easy, bring a hint on normal, and replay the melody on advanced`() {
        fun wrong(difficulty: Difficulty): Pair<OrchestraState, OrchestraState> {
            val c = { now: Long -> context(now, difficulty, listOf("a", "b")) }
            val s = game.create(c(0)).untilPlay(c)
            val other = Instrument.entries.first { it != s.melody[0] }
            return s to game.reduce(s, owner(s, other), OrchestraAction.Play(other), c(s.nextAt)).state
        }
        wrong(Difficulty.EASY).let { (before, after) -> assertEquals(before, after) }
        assertTrue(wrong(Difficulty.NORMAL).second.hint)
        assertEquals(Part.DEMO, wrong(Difficulty.ADVANCED).second.part)
    }

    @Test
    fun `a device cannot play an instrument it does not hold`() {
        val c = { now: Long -> context(now, Difficulty.EASY, listOf("a", "b")) }
        val s = game.create(c(0)).untilPlay(c)
        val stranger = listOf("a", "b").first { it != owner(s, s.melody[0]) }
        assertEquals(s, game.reduce(s, stranger, OrchestraAction.Play(s.melody[0]), c(0)).state)
    }

    @Test
    fun `instruments of a missing device are handed on`() {
        val s = game.create(context(0, Difficulty.EASY, listOf("a", "b", "c")))
        val left = RoundContext(listOf(Player("a"), Player("b", connected = false), Player("c")), Difficulty.EASY, 0, 1, Random(1))
        val after = game.onPlayersChanged(s, left)
        val held = (after.seats.getValue("a") + after.seats.getValue("c")).toSet()
        assertTrue(held.containsAll(s.melody))
    }
}
