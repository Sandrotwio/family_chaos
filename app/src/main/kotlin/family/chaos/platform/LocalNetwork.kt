package family.chaos.platform

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import family.chaos.networking.Addresses
import family.chaos.protocol.Protocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.net.Inet4Address

data class FoundGame(val service: String, val name: String, val address: String, val port: Int)

/** Announces and finds games with mDNS, and keeps the app on the Wi-Fi even when it has no internet. */
class LocalNetwork(context: Context) {
    private val app = context.applicationContext
    private val nsd = app.getSystemService(NsdManager::class.java)
    private val connectivity = app.getSystemService(ConnectivityManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val mutableFound = MutableStateFlow<List<FoundGame>>(emptyList())
    val found: StateFlow<List<FoundGame>> = mutableFound

    private var announcement: NsdManager.RegistrationListener? = null
    private var search: NsdManager.DiscoveryListener? = null
    private var wifi: ConnectivityManager.NetworkCallback? = null
    private var multicast: WifiManager.MulticastLock? = null
    private val toResolve = ArrayDeque<Pair<NsdServiceInfo, Int>>()
    private var resolving = false

    /** [address] travels along, because the lookup on the other phone may only yield an IPv6 address. */
    fun announce(name: String, address: String?) {
        stopAnnouncing()
        val info = NsdServiceInfo().apply {
            serviceName = name
            serviceType = Protocol.SERVICE_TYPE
            port = Protocol.PORT
            address?.let { setAttribute(ADDRESS, it) }
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            // Not fatal: guests can still use the room number or the QR code.
            override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) = Unit
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) = Unit
        }
        runCatching { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }.onSuccess { announcement = listener }
    }

    fun stopAnnouncing() {
        announcement?.let { runCatching { nsd.unregisterService(it) } }
        announcement = null
    }

    fun startSearch() {
        stopSearch()
        mutableFound.value = emptyList()
        multicast = app.getSystemService(WifiManager::class.java)?.createMulticastLock("family-chaos")?.apply {
            setReferenceCounted(false)
            acquire()
        }
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStartDiscoveryFailed(type: String, error: Int) = Unit
            override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
            override fun onServiceFound(info: NsdServiceInfo) {
                main.post {
                    toResolve += info to 1
                    resolveNext()
                }
            }
            override fun onServiceLost(info: NsdServiceInfo) {
                main.post { mutableFound.value = mutableFound.value.filterNot { it.service == info.serviceName } }
            }
        }
        runCatching { nsd.discoverServices(Protocol.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }.onSuccess { search = listener }
    }

    /** Older Android versions can only look up one service at a time. */
    @Suppress("DEPRECATION")
    private fun resolveNext() {
        if (resolving || search == null) return
        val (info, attempt) = toResolve.removeFirstOrNull() ?: return
        val session = search
        resolving = true
        val done = { result: NsdServiceInfo? ->
            main.post {
                // An answer to an earlier search must not disturb the current one.
                if (search === session) {
                    resolving = false
                    if (result != null) add(result) else if (attempt < MAX_LOOKUPS) retry(info, attempt + 1)
                    resolveNext()
                }
            }
            Unit
        }
        runCatching {
            nsd.resolveService(info, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, error: Int) = done(null)
                override fun onServiceResolved(info: NsdServiceInfo) = done(info)
            })
        }.onFailure { done(null) }
    }

    /** Lookups fail easily, for example while another app is doing one. */
    private fun retry(info: NsdServiceInfo, attempt: Int) {
        val session = search
        main.postDelayed({
            if (search === session && session != null) {
                toResolve += info to attempt
                resolveNext()
            }
        }, RETRY_MS)
    }

    @Suppress("DEPRECATION")
    private fun add(info: NsdServiceInfo) {
        val addresses = if (Build.VERSION.SDK_INT >= 34) info.hostAddresses else listOfNotNull(info.host)
        val address = info.attributes[ADDRESS]?.decodeToString()?.let { Addresses.resolve(it, null) }
            ?: addresses.filterIsInstance<Inet4Address>().firstOrNull()?.hostAddress
            ?: return
        val name = info.serviceName.substringBefore(" (")
        mutableFound.value = mutableFound.value.filterNot { it.address == address || it.service == info.serviceName } +
            FoundGame(info.serviceName, name, address, info.port)
    }

    fun stopSearch() {
        search?.let { runCatching { nsd.stopServiceDiscovery(it) } }
        search = null
        toResolve.clear()
        resolving = false
        multicast?.release()
        multicast = null
    }

    /** Without this, Android may send our traffic over mobile data when the Wi-Fi has no internet. */
    fun stayOnWifi() {
        if (wifi != null) return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                connectivity.bindProcessToNetwork(network)
            }
            override fun onLost(network: Network) {
                connectivity.bindProcessToNetwork(null)
            }
        }
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        runCatching { connectivity.registerNetworkCallback(request, callback) }.onSuccess { wifi = callback }
    }

    fun leaveWifi() {
        wifi?.let { runCatching { connectivity.unregisterNetworkCallback(it) } }
        wifi = null
        connectivity.bindProcessToNetwork(null)
    }

    private companion object {
        const val ADDRESS = "ip"
        const val MAX_LOOKUPS = 8
        const val RETRY_MS = 1_000L
    }
}
