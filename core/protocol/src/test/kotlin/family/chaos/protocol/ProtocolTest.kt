package family.chaos.protocol

import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProtocolTest {
    @Test
    fun `messages survive a round trip`() {
        listOf(
            ClientMessage.Hello(1, "s", "d", "t"), ClientMessage.Hello(1), ClientMessage.Profile(1, "Oma", "🦊", 3),
            ClientMessage.Ready(2, true), ClientMessage.Action(3, 4, JsonPrimitive(5)), ClientMessage.Ping(9), ClientMessage.Leave,
        ).forEach { assertEquals(it, Protocol.decodeClient(Protocol.encode(it))) }
        listOf(
            ServerMessage.Welcome("s", "d", "t", 4), ServerMessage.Pong(3), ServerMessage.Rejected(RejectReason.FULL),
            ServerMessage.State(Snapshot(1, Phase.LOBBY, you = "d", devices = emptyList(), config = GameConfig())),
        ).forEach { assertEquals(it, Protocol.decodeServer(Protocol.encode(it))) }
    }

    @Test
    fun `garbage is refused`() {
        listOf("", "null", "[]", "{", "{\"t\":\"shell\"}", "{\"t\":\"ready\"}", "x".repeat(20_000)).forEach {
            assertNull(it, Protocol.decodeClient(it))
        }
    }

    @Test
    fun `unknown fields from a newer app are ignored`() {
        assertEquals(ClientMessage.Ping(1), Protocol.decodeClient("""{"t":"ping","time":1,"new":true}"""))
    }
}
