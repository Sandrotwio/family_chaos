package family.chaos.networking

import family.chaos.protocol.ClientMessage
import family.chaos.protocol.Protocol
import family.chaos.protocol.RejectReason
import family.chaos.protocol.ServerMessage
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** A guest phone. Keeps trying to come back to its seat until [close] is called or the host says no. */
class GameClient(
    private val address: String,
    private val port: Int = Protocol.PORT,
    private val retryMs: Long = 1_000,
) : GameConnection() {
    private data class Seat(val sessionId: String, val deviceId: String, val token: String)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http = HttpClient(CIO) { install(WebSockets) }
    private val outbox = Channel<ClientMessage>(32, BufferOverflow.DROP_OLDEST)
    @Volatile private var seat: Seat? = null
    @Volatile private var closedBy: RejectReason? = null
    private var job: Job? = null

    fun connect() {
        if (job != null) return
        job = scope.launch {
            var failures = 0
            while (isActive) {
                val wasConnected = try {
                    talk()
                } catch (e: CancellationException) {
                    if (!isActive) throw e
                    false
                } catch (_: Exception) {
                    false
                }
                closedBy?.let {
                    mutableLink.value = Link.Closed(it)
                    return@launch
                }
                failures = if (wasConnected) 0 else failures + 1
                if (seat == null && failures >= FIRST_TRIES) {
                    mutableLink.value = Link.Closed(null)
                    return@launch
                }
                if (seat != null) mutableLink.value = Link.Reconnecting
                delay(retryMs * failures.coerceIn(1, 3))
            }
        }
    }

    /** Runs one connection until it ends. Returns whether the host had let us in. */
    private suspend fun talk(): Boolean {
        var welcomed = false
        // Input from before the interruption belongs to an old picture of the game.
        while (outbox.tryReceive().isSuccess) Unit
        http.webSocket(host = address, port = port, path = "/ws") {
            val known = seat
            send(Frame.Text(Protocol.encode(ClientMessage.Hello(Protocol.VERSION, known?.sessionId, known?.deviceId, known?.token))))
            val writer = launch { for (message in outbox) send(Frame.Text(Protocol.encode(message))) }
            val heartbeat = launch {
                while (isActive) {
                    delay(Protocol.HEARTBEAT_MS)
                    send(Frame.Text(Protocol.encode(ClientMessage.Ping(System.currentTimeMillis()))))
                }
            }
            try {
                while (true) {
                    val frame = withTimeoutOrNull(Protocol.TIMEOUT_MS) { incoming.receiveCatching().getOrNull() } ?: break
                    if (frame !is Frame.Text) continue
                    when (val message = Protocol.decodeServer(frame.readText())) {
                        is ServerMessage.Welcome -> {
                            seat = Seat(message.sessionId, message.deviceId, message.token)
                            seq.set(message.lastSeq)
                            welcomed = true
                        }
                        is ServerMessage.State -> {
                            mutableSnapshot.value = message.snapshot
                            mutableLink.value = Link.Connected
                        }
                        is ServerMessage.Rejected -> {
                            closedBy = message.reason
                            break
                        }
                        is ServerMessage.Pong, null -> Unit
                    }
                }
            } finally {
                writer.cancel()
                heartbeat.cancel()
            }
        }
        return welcomed
    }

    override fun send(message: ClientMessage) {
        // Without a connection a tap is dropped; the screen shows that the phone is reconnecting.
        if (link.value == Link.Connected) outbox.trySend(message)
    }

    override fun close() {
        send(ClientMessage.Leave)
        scope.launch {
            delay(200)
            http.close()
            scope.cancel()
        }
    }

    private companion object {
        const val FIRST_TRIES = 3
    }
}
