package family.chaos.networking

import family.chaos.engine.HostCommand
import family.chaos.games.animal.AnimalAction
import family.chaos.games.animal.AnimalView
import family.chaos.games.ball.BallAction
import family.chaos.games.ball.BallView
import family.chaos.games.orchestra.OrchestraAction
import family.chaos.games.orchestra.OrchestraView
import family.chaos.games.orchestra.Part
import family.chaos.protocol.GameConfig
import family.chaos.protocol.Phase
import family.chaos.protocol.Protocol
import family.chaos.protocol.RejectReason
import family.chaos.protocol.Snapshot
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket

/** Real sockets on this computer, no fakes. */
class NetworkTest {
    private val port = ServerSocket(0).use { it.localPort }
    private val host = GameHost(allGames, "Test", port = port)
    private val clients = mutableListOf<GameClient>()

    private fun client() = GameClient("127.0.0.1", port, retryMs = 100).also { clients += it; it.connect() }
    private suspend fun GameConnection.await(what: (Snapshot) -> Boolean) = withTimeout(20_000) { snapshot.first { it != null && what(it) }!! }

    @After
    fun tearDown() {
        clients.forEach { it.close() }
        host.stop()
    }

    @Test
    fun `three devices play a complete session of all three games`() = runBlocking {
        host.start()
        val seats = listOf(host.local, client(), client())
        host.local.await { it.devices.size == 3 }
        host.command(HostCommand.Configure(GameConfig(rounds = 3, games = listOf("rollingball", "animalchaos", "orchestra"))))
        host.command(HostCommand.Start)
        for (round in 0 until 3) {
            seats.forEach { seat -> seat.await { it.phase == Phase.INTRO && it.round == round }; seat.ready(true) }
            withTimeout(40_000) {
                while (host.local.snapshot.value!!.phase != Phase.RESULT) {
                    seats.forEach { it.move() }
                    delay(20)
                }
            }
            seats.forEach { seat -> seat.await { it.phase == Phase.RESULT } }
            host.command(HostCommand.Next)
        }
        seats.forEach { assertTrue(it.await { s -> s.phase == Phase.FINAL }.totalStars in 9..27) }
    }

    /** Plays only from what this device is shown, like a person would. */
    private fun GameConnection.move() {
        val s = snapshot.value ?: return
        val game = s.game ?: return
        val json = Protocol.json
        when (s.gameId) {
            "rollingball" -> {
                val v = json.decodeFromJsonElement(BallView.serializer(), game)
                val gate = v.gates.indexOfFirst { it.helper == s.you && it.taps > 0 }
                val move = if (gate >= 0) BallAction.TapGate(v.index, gate) else if (v.mine && v.gates.all { it.taps == 0 }) BallAction.Exit(v.index) else return
                action(s.stage, json.encodeToJsonElement(BallAction.serializer(), move))
            }
            "animalchaos" -> {
                val v = json.decodeFromJsonElement(AnimalView.serializer(), game)
                val move = when {
                    v.performing -> if (v.revealed) AnimalAction.Next(v.turn, true) else return
                    v.revealed || v.solved -> return
                    else -> AnimalAction.Guess(v.turn, v.options.first { it !in v.wrong })
                }
                action(s.stage, json.encodeToJsonElement(AnimalAction.serializer(), move))
            }
            "orchestra" -> {
                val v = json.decodeFromJsonElement(OrchestraView.serializer(), game)
                val next = v.next ?: return
                if (v.part == Part.PLAY && next in v.mine) action(s.stage, json.encodeToJsonElement(OrchestraAction.serializer(), OrchestraAction.Play(next)))
            }
        }
    }

    @Test
    fun `client finds its seat again after the host restarts`() = runBlocking {
        var saved: family.chaos.engine.SessionState? = null
        val port = ServerSocket(0).use { it.localPort }
        val first = GameHost(allGames, "Test", save = { saved = it }, port = port)
        first.start()
        val guest = GameClient("127.0.0.1", port, retryMs = 100).also { clients += it; it.connect() }
        val id = guest.await { it.devices.size == 2 }.you
        guest.profile("Oma", "🐢", 2)
        guest.await { s -> s.devices.any { it.name == "Oma" } }
        first.command(HostCommand.Start)
        guest.await { it.phase == Phase.INTRO }
        withTimeout(5_000) { while (saved?.phase != Phase.INTRO) delay(50) }
        // Like a crash: the port closes without a goodbye.
        val field = GameHost::class.java.getDeclaredField("server").also { it.isAccessible = true }
        (field.get(first) as io.ktor.server.engine.EmbeddedServer<*, *>).stop(0, 0)
        withTimeout(20_000) { guest.link.first { it == Link.Reconnecting } }
        val second = GameHost(allGames, "Test", restored = saved, port = port)
        second.start()
        try {
            withTimeout(20_000) { guest.link.first { it == Link.Connected } }
            val s = second.local.await { s -> s.devices.count { it.connected } == 2 }
            assertEquals("Oma", s.devices.first { it.id == id }.name)
            assertEquals(Phase.INTRO, s.phase)
        } finally {
            second.stop()
        }
    }

    @Test
    fun `removed guests and guests of a closed game are told why`() = runBlocking {
        host.start()
        val a = client()
        val id = a.await { it.devices.size == 2 }.you
        host.command(HostCommand.Remove(id))
        assertEquals(Link.Closed(RejectReason.REMOVED), withTimeout(5_000) { a.link.first { it is Link.Closed } })
        val b = client()
        b.await { it.devices.size == 2 }
        host.stop()
        assertEquals(Link.Closed(RejectReason.CLOSED), withTimeout(5_000) { b.link.first { it is Link.Closed } })
    }

    @Test
    fun `connecting to nothing ends with a clear state`() = runBlocking {
        assertEquals(Link.Closed(null), withTimeout(20_000) { client().link.first { it is Link.Closed } })
    }

    @Test
    fun `web files are served, other paths and foreign web pages are not`() = runBlocking {
        host.start()
        val http = HttpClient(CIO) { install(WebSockets) }
        val base = "http://127.0.0.1:$port"
        assertTrue(http.get("$base/").bodyAsText().contains("app.js"))
        assertTrue(http.get("$base/info").bodyAsText().contains("family-chaos"))
        assertEquals(200, http.get("$base/web/drum.wav").status.value)
        listOf("nothing.js", "..%2F..%2Fetc%2Fpasswd", "").forEach { assertEquals(404, http.get("$base/web/$it").status.value) }
        var answer: String? = null
        runCatching {
            http.webSocket("ws://127.0.0.1:$port/ws", { header("Origin", "http://evil.example") }) {
                send(Frame.Text("""{"t":"hello","version":1}"""))
                answer = (incoming.receive() as? Frame.Text)?.readText()
            }
        }
        assertNull(answer)
        http.webSocket("ws://127.0.0.1:$port/ws") {
            send(Frame.Text("DROP TABLE"))
            assertTrue((incoming.receive() as Frame.Text).readText().contains("INVALID"))
        }
        assertEquals(1, host.local.snapshot.value!!.devices.size)
        http.close()
    }

    @Test
    fun `scan finds the game among silent addresses`() = runBlocking {
        host.start()
        // The whole 127.0.0.x block belongs to this computer, so the host answers on each of them.
        val hits = LanScan.find(listOf("127.0.0.9"), port)
        assertEquals(253, hits.size)
        assertEquals("Test", hits.first().info.name)
        assertFalse(hits.any { it.address == "127.0.0.9" })
        assertNull(LanScan.ask("127.0.0.1", ServerSocket(0).use { it.localPort }))
        // Something else on the port must not look like a game.
        ServerSocket(0).use { other ->
            Thread { other.accept().use { it.getOutputStream().write("HTTP/1.1 200 OK\r\n\r\n<html>".toByteArray()) } }.start()
            assertNull(LanScan.ask("127.0.0.1", other.localPort))
        }
    }

    @Test
    fun `room numbers and addresses are understood`() {
        assertEquals("192.168.1.42", Addresses.resolve("42", "192.168.1.7"))
        assertEquals("10.0.0.5", Addresses.resolve(" http://10.0.0.5:8787/ ", null))
        assertEquals("10.0.0.5", Addresses.resolve("10,0,0,5", null))
        listOf("", "abc", "300", "1.2.3", "1.2.3.4.5").forEach { assertNull(it, Addresses.resolve(it, "192.168.1.7")) }
        assertNull(Addresses.resolve("42", null))
        assertFalse(Addresses.roomNumber("192.168.1.42").contains('.'))
    }
}
