package family.chaos.networking

import family.chaos.audio.Sound
import family.chaos.audio.Synth
import family.chaos.engine.GameSession
import family.chaos.engine.HostCommand
import family.chaos.engine.JoinResult
import family.chaos.engine.MinigameRegistry
import family.chaos.engine.SessionState
import family.chaos.protocol.ClientMessage
import family.chaos.protocol.HostInfo
import family.chaos.protocol.Protocol
import family.chaos.protocol.RejectReason
import family.chaos.protocol.ServerMessage
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.withCharset
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.header
import io.ktor.server.request.host
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URI
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.asKotlinRandom

/**
 * The phone that runs the game: the authoritative session, the WebSocket server for other phones,
 * and the small web page for phones without the app. The session is touched only on [session].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GameHost(
    registry: MinigameRegistry,
    private val name: String,
    restored: SessionState? = null,
    private val save: (SessionState) -> Unit = {},
    /** False only for development, when no phone is the host. */
    hostPlays: Boolean = true,
    private val port: Int = Protocol.PORT,
) {
    private val secure = SecureRandom()
    private val session = Dispatchers.Default.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + session)
    private val game = GameSession(registry, secure.asKotlinRandom(), ::newId, { System.nanoTime() / 1_000_000 }, restored)
    private val peers = mutableMapOf<String, Peer>()
    private val sockets = AtomicInteger(0)
    private var published = -1L
    private var saved = -1L
    private var server: EmbeddedServer<*, *>? = null

    /** The host's own seat in the game. It takes a shortcut past the network. */
    val local = LocalConnection()

    private class Peer(val outbox: Channel<String>) {
        @Volatile var lastSeen = System.nanoTime()
    }

    init {
        if (hostPlays) {
            val seat = game.state.devices.find { it.host }
            val hello = ClientMessage.Hello(Protocol.VERSION, game.state.sessionId.takeIf { seat != null }, seat?.id, seat?.token)
            val joined = game.join(hello, host = true)
            if (joined is JoinResult.Joined) local.seat(joined.device.id, joined.device.lastSeq)
        }
        publish()
    }

    /** Opens the port. Throws [java.io.IOException] when it is already taken. */
    suspend fun start() {
        val engine = embeddedServer(CIO, port = port, host = "0.0.0.0") {
            install(WebSockets) { maxFrameSize = Protocol.MAX_MESSAGE_BYTES.toLong() }
            routing {
                get("/info") {
                    call.respondText(
                        Protocol.json.encodeToString(HostInfo.serializer(), HostInfo(version = Protocol.VERSION, name = name)),
                        ContentType.Application.Json,
                    )
                }
                get("/") { WebFiles.serve("index.html")?.let { call.respondBytes(it.bytes, it.type) } ?: call.respond(HttpStatusCode.NotFound) }
                get("/web/{file}") {
                    val file = WebFiles.serve(call.parameters["file"].orEmpty())
                    call.response.header(HttpHeaders.CacheControl, "no-cache")
                    if (file == null) call.respond(HttpStatusCode.NotFound) else call.respondBytes(file.bytes, file.type)
                }
                webSocket("/ws") {
                    val origin = call.request.header(HttpHeaders.Origin)
                    // A web page from elsewhere must not be able to talk to the game through somebody's browser.
                    if (origin != null && runCatching { URI(origin).host }.getOrNull() != call.request.host()) {
                        close()
                    } else {
                        serve()
                    }
                }
            }
        }
        withContext(Dispatchers.IO) {
            java.net.ServerSocket().use { probe ->
                probe.reuseAddress = true
                probe.bind(java.net.InetSocketAddress("0.0.0.0", port))
            }
            engine.startSuspend(wait = false)
        }
        server = engine
        scope.launch {
            while (isActive) {
                delay(TICK_MS)
                game.tick()
                dropSilentPeers()
                publish()
            }
        }
        scope.launch {
            while (isActive) {
                delay(SAVE_EVERY_MS)
                if (saved != game.revision) {
                    saved = game.revision
                    val state = game.state
                    withContext(Dispatchers.IO) { save(state) }
                }
            }
        }
    }

    fun command(command: HostCommand) {
        scope.launch {
            game.command(command)
            publish()
        }
    }

    /** Tells everybody the game is over and frees the port. */
    fun stop() {
        runBlocking(session) {
            peers.values.forEach { it.outbox.trySend(Protocol.encode(ServerMessage.Rejected(RejectReason.CLOSED))) }
            delay(150)
        }
        scope.cancel()
        server?.stop(100, 500)
    }

    // ---- one socket ------------------------------------------------------------------------------

    private suspend fun DefaultWebSocketServerSession.serve() {
        if (sockets.incrementAndGet() > MAX_SOCKETS) {
            sockets.decrementAndGet()
            return close()
        }
        var id: String? = null
        val peer = Peer(Channel(OUTBOX, BufferOverflow.DROP_OLDEST))
        try {
            val first = withTimeoutOrNull(HELLO_TIMEOUT_MS) { incoming.receiveCatching().getOrNull() } as? Frame.Text
            val hello = first?.let { Protocol.decodeClient(it.readText()) } as? ClientMessage.Hello
                ?: return send(Frame.Text(Protocol.encode(ServerMessage.Rejected(RejectReason.INVALID))))
            val answer = withContext(session) {
                when (val result = game.join(hello)) {
                    is JoinResult.Refused -> ServerMessage.Rejected(result.reason)
                    is JoinResult.Joined -> {
                        val device = result.device
                        id = device.id
                        // The same phone on a new socket replaces its old one.
                        peers.put(device.id, peer)?.outbox?.close()
                        ServerMessage.Welcome(game.state.sessionId, device.id, device.token, device.lastSeq)
                    }
                }
            }
            send(Frame.Text(Protocol.encode(answer)))
            val device = id ?: return
            withContext(session) {
                snapshot(device)?.let { peer.outbox.trySend(it) }
                publish()
            }
            val writer = launch {
                for (text in peer.outbox) send(Frame.Text(text))
                close()
            }
            var windowStart = System.nanoTime()
            var inWindow = 0
            for (frame in incoming) {
                val now = System.nanoTime()
                peer.lastSeen = now
                if (now - windowStart > 1_000_000_000L) {
                    windowStart = now
                    inWindow = 0
                }
                if (++inWindow > MAX_PER_SECOND || frame !is Frame.Text) continue
                when (val message = Protocol.decodeClient(frame.readText())) {
                    null -> Unit
                    is ClientMessage.Ping -> peer.outbox.trySend(Protocol.encode(ServerMessage.Pong(message.time)))
                    else -> withContext(session) {
                        game.handle(device, message)
                        publish()
                    }
                }
            }
            writer.cancel()
        } finally {
            sockets.decrementAndGet()
            id?.let { device ->
                scope.launch {
                    if (peers[device] === peer) {
                        peers.remove(device)
                        game.setConnected(device, false)
                        publish()
                    }
                }
            }
        }
    }

    private fun dropSilentPeers() {
        val limit = System.nanoTime() - Protocol.TIMEOUT_MS * 1_000_000
        peers.filterValues { it.lastSeen < limit }.forEach { (id, peer) ->
            peers.remove(id)
            peer.outbox.close()
            game.setConnected(id, false)
        }
    }

    private fun snapshot(id: String) = game.snapshotFor(id)?.let { Protocol.encode(ServerMessage.State(it)) }

    private fun publish() {
        if (published == game.revision) return
        published = game.revision
        local.update()
        for ((id, peer) in peers.toMap()) {
            val text = snapshot(id)
            if (text != null) {
                peer.outbox.trySend(text)
            } else {
                peers.remove(id)
                peer.outbox.trySend(Protocol.encode(ServerMessage.Rejected(RejectReason.REMOVED)))
                peer.outbox.close()
            }
        }
    }

    private fun newId(): String = ByteArray(12).also(secure::nextBytes).joinToString("") { "%02x".format(it) }

    inner class LocalConnection : GameConnection() {
        private var id: String? = null

        internal fun seat(device: String, lastSeq: Long) {
            id = device
            seq.set(lastSeq)
            mutableLink.value = Link.Connected
        }

        internal fun update() {
            mutableSnapshot.value = id?.let { game.snapshotFor(it) }
        }

        override fun send(message: ClientMessage) {
            val device = id ?: return
            scope.launch {
                game.handle(device, message)
                publish()
            }
        }

        override fun close() = Unit
    }

    private companion object {
        const val TICK_MS = 100L
        const val SAVE_EVERY_MS = 1_000L
        const val HELLO_TIMEOUT_MS = 5_000L
        const val OUTBOX = 64
        const val MAX_SOCKETS = 40
        const val MAX_PER_SECOND = 60
    }
}

/** The files of the browser version. Only names on this list can be requested. */
internal object WebFiles {
    class File(val bytes: ByteArray, val type: ContentType)

    private val types = mapOf(
        "index.html" to ContentType.Text.Html.withCharset(Charsets.UTF_8),
        "style.css" to ContentType.Text.CSS.withCharset(Charsets.UTF_8),
        "app.js" to ContentType.Application.JavaScript.withCharset(Charsets.UTF_8),
        "ball.js" to ContentType.Application.JavaScript.withCharset(Charsets.UTF_8),
        "texts.js" to ContentType.Application.JavaScript.withCharset(Charsets.UTF_8),
    )
    private val cache = java.util.concurrent.ConcurrentHashMap<String, File>()

    fun serve(name: String): File? {
        cache[name]?.let { return it }
        val file = types[name]?.let { type ->
            javaClass.getResourceAsStream("/web/$name")?.use { File(it.readBytes(), type) }
        } ?: Sound.entries.find { "${it.name.lowercase()}.wav" == name }?.let { File(Synth.wav(it), ContentType("audio", "wav")) }
        return file?.also { cache[name] = it }
    }
}
