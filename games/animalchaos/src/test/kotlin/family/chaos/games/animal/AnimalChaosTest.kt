package family.chaos.games.animal

import family.chaos.engine.Player
import family.chaos.engine.RoundContext
import family.chaos.protocol.Difficulty
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class AnimalChaosTest {
    private val game = AnimalChaos()
    private fun context(vararg ids: String, round: Int = 0, difficulty: Difficulty = Difficulty.EASY, gone: Set<String> = emptySet()) =
        RoundContext(ids.map { Player(it, it !in gone) }, difficulty, round, 0, Random(round + 7))

    private fun AnimalState.guess(who: String, prompt: Prompt, c: RoundContext) =
        game.reduce(this, who, AnimalAction.Guess(turn, prompt), c).state

    @Test
    fun `there are enough pictures and four different options containing the answer`() {
        assertTrue(Prompt.entries.size >= 20)
        for (difficulty in Difficulty.entries) repeat(50) {
            val s = game.create(context("a", "b", round = it, difficulty = difficulty))
            assertEquals(4, s.options.toSet().size)
            assertTrue(s.prompt in s.options)
        }
    }

    @Test
    fun `first try earns three stars, later tries fewer, and nobody gets zero`() {
        val c = context("a", "b", "c")
        var s = game.create(c)
        val wrong = s.options.filter { it != s.prompt }
        s = s.guess("b", s.prompt, c)
        wrong.forEach { s = s.guess("c", it, c) }
        s = s.guess("c", s.prompt, c)
        assertTrue(s.revealed)
        assertEquals(listOf(3), s.earned["b"])
        assertEquals(listOf(1), s.earned["c"])
        assertEquals(listOf(2), s.earned["a"])
    }

    @Test
    fun `performer rotates and the round ends`() {
        val c = context("a", "b", "c")
        var s = game.create(c)
        val performers = mutableListOf<String>()
        while (!game.isComplete(s)) {
            performers += s.performer
            s = game.reduce(s, s.performer, AnimalAction.Next(s.turn, false), c).state
            s = game.reduce(s, s.performer, AnimalAction.Next(s.turn, true), c).state
        }
        assertEquals(listOf("a", "b", "c"), performers)
    }

    @Test
    fun `answer is hidden from guessers until revealed`() {
        val c = context("a", "b")
        val s = game.create(c)
        fun view(state: AnimalState, id: String) = Json.decodeFromJsonElement(AnimalView.serializer(), game.view(state, id, c))
        assertEquals(s.prompt, view(s, "a").prompt)
        assertNull(view(s, "b").prompt)
        assertEquals(s.prompt, view(s.guess("b", s.prompt, c), "b").prompt)
    }

    @Test
    fun `performer can ask for another picture but cannot guess`() {
        val c = context("a", "b")
        val s = game.create(c)
        assertEquals(s, s.guess("a", s.prompt, c))
        assertNotEquals(s.prompt, game.reduce(s, "a", AnimalAction.OtherPrompt(0), c).state.prompt)
        assertEquals(s, game.reduce(s, "b", AnimalAction.OtherPrompt(0), c).state)
    }

    @Test
    fun `round survives performer and guesser leaving`() {
        val s = game.create(context("a", "b", "c"))
        assertEquals("b", game.onPlayersChanged(s, context("a", "b", "c", gone = setOf("a"))).performer)
        val c = context("a", "b", "c")
        val waiting = s.guess("b", s.prompt, c)
        assertTrue(game.onPlayersChanged(waiting, context("a", "b", "c", gone = setOf("c"))).revealed)
    }
}
