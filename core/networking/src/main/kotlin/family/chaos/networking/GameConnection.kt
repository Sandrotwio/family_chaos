package family.chaos.networking

import family.chaos.protocol.ClientMessage
import family.chaos.protocol.RejectReason
import family.chaos.protocol.Snapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonElement
import java.util.concurrent.atomic.AtomicLong

sealed interface Link {
    data object Connecting : Link
    data object Connected : Link
    data object Reconnecting : Link
    data class Closed(val reason: RejectReason?) : Link
}

/** One device's side of a game. Screens use this and cannot tell host and guest apart. */
abstract class GameConnection {
    protected val mutableSnapshot = MutableStateFlow<Snapshot?>(null)
    protected val mutableLink = MutableStateFlow<Link>(Link.Connecting)
    protected val seq = AtomicLong(0)

    val snapshot: StateFlow<Snapshot?> = mutableSnapshot
    val link: StateFlow<Link> = mutableLink

    fun profile(name: String, avatar: String, players: Int) = send(ClientMessage.Profile(seq.incrementAndGet(), name, avatar, players))
    fun ready(ready: Boolean) = send(ClientMessage.Ready(seq.incrementAndGet(), ready))
    fun action(stage: Int, action: JsonElement) = send(ClientMessage.Action(seq.incrementAndGet(), stage, action))

    protected abstract fun send(message: ClientMessage)
    abstract fun close()
}
