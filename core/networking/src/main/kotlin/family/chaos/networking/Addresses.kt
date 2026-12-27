package family.chaos.networking

import java.net.Inet4Address
import java.net.NetworkInterface

object Addresses {
    /** The phone's own address in the Wi-Fi or its hotspot, or null when it is in neither. */
    fun local(): String? = all().firstOrNull()

    /** All addresses other phones might reach this one at, the most likely first. */
    fun all(): List<String> = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        .filter { runCatching { it.isUp && !it.isLoopback && !it.isPointToPoint }.getOrDefault(false) }
        // Mobile data and VPN addresses are of no use to the other phones.
        .filterNot { nic -> MOBILE.any { nic.name.startsWith(it) } }
        .sortedBy { nic -> PREFERRED.indexOfFirst { nic.name.startsWith(it) }.let { if (it < 0) PREFERRED.size else it } }
        .flatMap { it.inetAddresses.toList() }
        .filterIsInstance<Inet4Address>()
        .filter { it.isSiteLocalAddress }
        .mapNotNull { it.hostAddress }

    /** Short number people can read out: the last part of the address. */
    fun roomNumber(address: String): String = address.substringAfterLast('.')

    /** Accepts a room number or a full address. Returns null when it is neither. */
    fun resolve(input: String, own: String?): String? {
        // German number keyboards offer a comma instead of a dot.
        val text = input.trim().replace(',', '.').removePrefix("http://").substringBefore('/').substringBefore(':')
        val parts = text.split('.')
        fun ok(part: String) = part.length in 1..3 && part.all(Char::isDigit) && part.toInt() <= 255
        return when {
            parts.size == 4 && parts.all(::ok) -> text
            parts.size == 1 && ok(text) && own != null -> own.substringBeforeLast('.') + "." + text.toInt()
            else -> null
        }
    }

    private val MOBILE = listOf("rmnet", "ccmni", "pdp", "tun", "ppp", "dummy", "v4-")
    /** Somebody who switched on the hotspot wants it used, so it comes before the normal Wi-Fi. */
    private val PREFERRED = listOf("swlan", "softap", "ap", "wlan1", "wlan", "eth")
}
