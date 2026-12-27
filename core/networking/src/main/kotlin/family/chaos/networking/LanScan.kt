package family.chaos.networking

import family.chaos.protocol.HostInfo
import family.chaos.protocol.Protocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.channels.SelectionKey
import java.nio.channels.Selector
import java.nio.channels.SocketChannel

/**
 * Finds games by asking every address next to our own. Many routers swallow the multicast messages
 * that mDNS needs, but let ordinary connections between phones through.
 */
object LanScan {
    data class Hit(val address: String, val info: HostInfo)

    suspend fun find(own: List<String>, port: Int = Protocol.PORT): List<Hit> =
        withContext(Dispatchers.IO) { knock(own.flatMap(::neighbours).distinct(), port) }
            .mapNotNull { address -> ask(address, port)?.let { Hit(address, it) } }

    /** Tries all addresses at once on a single thread and returns those with an open port. */
    private fun knock(addresses: List<String>, port: Int): List<String> {
        val open = mutableListOf<String>()
        Selector.open().use { selector ->
            try {
                for (address in addresses) {
                    val channel = SocketChannel.open()
                    try {
                        channel.configureBlocking(false)
                        // Registered first, so the clean-up below finds it in any case.
                        val key = channel.register(selector, SelectionKey.OP_CONNECT, address)
                        if (channel.connect(InetSocketAddress(address, port))) {
                            open += address
                            key.cancel()
                            channel.close()
                        }
                    } catch (_: IOException) {
                        // For example "network unreachable" while the Wi-Fi is changing.
                        channel.close()
                    }
                }
                val end = System.nanoTime() + KNOCK_MS * 1_000_000
                while (true) {
                    val left = (end - System.nanoTime()) / 1_000_000
                    if (left <= 0 || selector.keys().isEmpty()) break
                    selector.select(left)
                    for (key in selector.selectedKeys().toList()) {
                        val channel = key.channel() as SocketChannel
                        if (runCatching { channel.finishConnect() }.getOrDefault(false)) open += key.attachment() as String
                        channel.close()
                    }
                    selector.selectedKeys().clear()
                }
            } finally {
                selector.keys().toList().forEach { it.channel().close() }
            }
        }
        return open
    }

    /** The other 253 addresses that share the first three numbers. */
    fun neighbours(own: String): List<String> {
        val prefix = own.substringBeforeLast('.')
        return (1..254).map { "$prefix.$it" }.filter { it != own }
    }

    /** The game at [address], or null when nobody answers there. */
    suspend fun ask(address: String, port: Int = Protocol.PORT, timeoutMs: Int = 700): HostInfo? = withContext(Dispatchers.IO) {
        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(address, port), timeoutMs)
                socket.soTimeout = 2_000
                socket.getOutputStream().write("GET /info HTTP/1.1\r\nHost: $address:$port\r\nConnection: close\r\n\r\n".toByteArray())
                val answer = ByteArray(MAX_ANSWER)
                var size = 0
                while (size < answer.size) {
                    val count = socket.getInputStream().read(answer, size, answer.size - size)
                    if (count < 0) break
                    size += count
                }
                val body = answer.decodeToString(0, size).substringAfter("\r\n\r\n", "")
                Protocol.json.decodeFromString(HostInfo.serializer(), body).takeIf { it.app == HostInfo(version = 0, name = "").app }
            }
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private const val KNOCK_MS = 1_000L
    private const val MAX_ANSWER = 4_096
}
