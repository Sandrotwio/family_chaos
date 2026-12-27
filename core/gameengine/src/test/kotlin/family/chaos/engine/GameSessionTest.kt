package family.chaos.engine

import family.chaos.protocol.Achievement
import family.chaos.protocol.ClientMessage
import family.chaos.protocol.Difficulty
import family.chaos.protocol.GameConfig
import family.chaos.protocol.GameMode
import family.chaos.protocol.PauseReason
import family.chaos.protocol.Phase
import family.chaos.protocol.Protocol
import family.chaos.protocol.RejectReason
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test
import kotlin.random.Random

@Serializable
data class CountState(val taps: Map<String, Int> = emptyMap(), val since: Long = 0, val lastTick: Long = 0)

/** Smallest possible minigame: over after three taps. Shows that new games need no engine change. */
class CountGame(override val id: String = "count") : Minigame<CountState, Int> {
    override val icon = "1"
    override val stateSerializer = CountState.serializer()
    override val actionSerializer = Int.serializer()
    override fun create(context: RoundContext) = CountState(since = context.now)
    override fun reduce(state: CountState, from: String, action: Int, context: RoundContext) =
        Step(state.copy(taps = state.taps + (from to (state.taps[from] ?: 0) + action)))
    override fun tick(state: CountState, context: RoundContext) = Step(state.copy(lastTick = context.now))
    override fun isComplete(state: CountState) = state.taps.values.sum() >= 3
    override fun stars(state: CountState, context: RoundContext) = context.active.associate { it.id to if (isComplete(state)) 9 else 0 }
    override fun view(state: CountState, viewer: String, context: RoundContext): JsonElement = JsonPrimitive(state.taps.values.sum())
}

class GameSessionTest {
    private var now = 0L
    private var ids = 0
    private val registry = MinigameRegistry(listOf(CountGame(), CountGame("other")))
    private fun session(restored: SessionState? = null) = GameSession(registry, Random(1), { "id${ids++}" }, { now }, restored)

    private fun GameSession.enter(host: Boolean = false) =
        (join(ClientMessage.Hello(Protocol.VERSION), host) as JoinResult.Joined).device

    private val seqs = mutableMapOf<String, Long>()
    private fun next(id: String) = (seqs[id] ?: 0L).plus(1).also { seqs[id] = it }
    private fun GameSession.tap(id: String, n: Int = 1) = handle(id, ClientMessage.Action(next(id), state.stage, JsonPrimitive(n)))
    private fun GameSession.ready(id: String) = handle(id, ClientMessage.Ready(next(id), true))

    private fun running(mode: GameMode = GameMode.COOPERATIVE, rounds: Int = 2): Triple<GameSession, Device, Device> {
        val s = session()
        val a = s.enter(host = true)
        val b = s.enter()
        s.command(HostCommand.Configure(GameConfig(mode, rounds, listOf("count", "other"), Difficulty.EASY)))
        s.command(HostCommand.Start)
        return Triple(s, a, b)
    }

    @Test
    fun `full game runs from lobby to final with stars and achievements`() {
        val (s, a, b) = running()
        repeat(2) { round ->
            assertEquals(Phase.INTRO, s.state.phase)
            s.ready(a.id)
            assertEquals("waits for everybody", Phase.INTRO, s.state.phase)
            s.ready(b.id)
            assertEquals(Phase.PLAYING, s.state.phase)
            s.tap(a.id); s.tap(b.id); s.tap(b.id)
            assertEquals(Phase.RESULT, s.state.phase)
            assertEquals("capped at three", mapOf(a.id to 3, b.id to 3), s.state.roundStars)
            assertEquals(6 * (round + 1), s.snapshotFor(a.id)!!.totalStars)
            s.command(HostCommand.Next)
        }
        assertEquals(Phase.FINAL, s.state.phase)
        assertEquals(listOf("count", "other"), s.state.history.map { it.gameId })
        assertTrue(Achievement.PERFECT_TEAMWORK in s.state.achievements)
        assertTrue(Achievement.EVERYONE_PARTICIPATED in s.state.achievements)
        s.command(HostCommand.BackToLobby)
        assertEquals(Phase.LOBBY, s.state.phase)
        assertEquals(0, s.snapshotFor(a.id)!!.totalStars)
    }

    @Test
    fun `duplicate, late and malformed actions do nothing`() {
        val (s, a, _) = running()
        s.command(HostCommand.Begin)
        val message = ClientMessage.Action(50, s.state.stage, JsonPrimitive(1))
        s.handle(a.id, message)
        s.handle(a.id, message)
        assertEquals(JsonPrimitive(1), s.snapshotFor(a.id)!!.game)
        s.handle(a.id, ClientMessage.Action(51, s.state.stage - 1, JsonPrimitive(1)))
        s.handle(a.id, ClientMessage.Action(52, s.state.stage, JsonPrimitive("rm -rf")))
        s.handle("stranger", ClientMessage.Action(53, s.state.stage, JsonPrimitive(1)))
        assertEquals(JsonPrimitive(1), s.snapshotFor(a.id)!!.game)
    }

    @Test
    fun `skipped round still gives everybody a star, and repeat takes them back`() {
        val (s, a, b) = running()
        s.command(HostCommand.Begin)
        s.command(HostCommand.Skip)
        assertEquals(mapOf(a.id to 1, b.id to 1), s.state.roundStars)
        s.command(HostCommand.Repeat)
        assertEquals(Phase.INTRO, s.state.phase)
        assertEquals(0, s.snapshotFor(a.id)!!.totalStars)
        assertEquals(0, s.state.round)
    }

    @Test
    fun `reconnecting needs the right token and keeps seat, stars and name`() {
        val (s, a, b) = running()
        s.handle(b.id, ClientMessage.Profile(next(b.id), "  Opa\n ", "🐢", 3))
        s.setConnected(b.id, false)
        val wrong = s.join(ClientMessage.Hello(Protocol.VERSION, s.state.sessionId, b.id, "guess")) as JoinResult.Joined
        assertTrue(wrong.device.id != b.id)
        val back = s.join(ClientMessage.Hello(Protocol.VERSION, s.state.sessionId, b.id, b.token)) as JoinResult.Joined
        assertEquals(b.id, back.device.id)
        assertEquals("Opa", back.device.name)
        assertEquals(3, back.device.players)
        assertTrue(back.device.connected)
        assertEquals(a.id, s.state.devices.first().id)
    }

    @Test
    fun `a missing device does not block the ready check`() {
        val (s, a, b) = running()
        s.ready(a.id)
        s.setConnected(b.id, false)
        assertEquals(Phase.PLAYING, s.state.phase)
    }

    @Test
    fun `pause blocks actions and stops the game clock`() {
        val (s, a, _) = running()
        s.command(HostCommand.Begin)
        now += 100; s.tick()
        val before = s.state.playTime
        s.command(HostCommand.Pause(PauseReason.HOST_AWAY))
        s.tap(a.id)
        repeat(50) { now += 100; s.tick() }
        assertEquals(JsonPrimitive(0), s.snapshotFor(a.id)!!.game)
        assertEquals(before, s.state.playTime)
        s.command(HostCommand.Resume)
        s.tap(a.id)
        assertEquals(JsonPrimitive(1), s.snapshotFor(a.id)!!.game)
    }

    @Test
    fun `saved game continues after a restart`() {
        val (s, a, b) = running()
        s.command(HostCommand.Begin)
        s.tap(a.id)
        val text = Protocol.json.encodeToString(SessionState.serializer(), s.state)
        val again = session(Protocol.json.decodeFromString(SessionState.serializer(), text))
        assertEquals(PauseReason.HOST, again.state.paused)
        assertFalse(again.device(b.id)!!.connected)
        again.join(ClientMessage.Hello(Protocol.VERSION, s.state.sessionId, b.id, b.token))
        again.command(HostCommand.Resume)
        again.tap(b.id, 2)
        assertEquals(Phase.RESULT, again.state.phase)
    }

    @Test
    fun `never more than twenty people, and every device has its own avatar`() {
        val s = session()
        val a = s.enter(true)
        val b = s.enter()
        s.handle(a.id, ClientMessage.Profile(next(a.id), "", a.avatar, 99))
        s.handle(b.id, ClientMessage.Profile(next(b.id), "", a.avatar, 99))
        assertEquals(20, s.state.devices.sumOf { it.players })
        assertEquals(2, s.state.devices.map { it.avatar }.toSet().size)
        assertEquals(JoinResult.Refused(RejectReason.FULL), s.join(ClientMessage.Hello(Protocol.VERSION)))
        val full = session()
        repeat(20) { full.enter() }
        assertEquals(20, full.state.devices.map { it.avatar }.toSet().size)
    }

    @Test
    fun `other protocol versions are refused`() {
        assertEquals(JoinResult.Refused(RejectReason.VERSION), session().join(ClientMessage.Hello(99)))
    }

    @Test
    fun `people sharing a phone take turns`() {
        val (s, a, _) = running()
        s.handle(a.id, ClientMessage.Profile(next(a.id), "", a.avatar, 2))
        assertEquals(1, s.snapshotFor(a.id)!!.person)
        s.command(HostCommand.Skip)
        assertEquals(2, s.snapshotFor(a.id)!!.person)
    }

    @Test
    fun `chaos mode never repeats a game directly`() {
        val (s, _, _) = running(GameMode.CHAOS, rounds = 8)
        assertEquals(8, s.state.playlist.size)
        assertTrue(s.state.playlist.zipWithNext().none { (x, y) -> x == y })
    }

    @Test
    fun `a game cannot start alone, but can with a practice partner`() {
        val s = session()
        s.enter(true)
        assertFalse(s.canStart())
        s.command(HostCommand.AddBot)
        assertTrue(s.canStart())
    }

    @Test
    fun `registry refuses duplicate ids`() {
        assertThrows(IllegalArgumentException::class.java) { MinigameRegistry(listOf(CountGame(), CountGame())) }
        assertNull(registry["unknown"])
    }
}
