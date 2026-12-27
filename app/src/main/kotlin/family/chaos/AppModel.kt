package family.chaos

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import family.chaos.audio.Sound
import family.chaos.engine.HostCommand
import family.chaos.engine.MinigameRegistry
import family.chaos.engine.SessionState
import family.chaos.games.animal.AnimalChaos
import family.chaos.games.ball.RollingBall
import family.chaos.games.orchestra.Freestyle
import family.chaos.games.orchestra.Orchestra
import family.chaos.networking.Addresses
import family.chaos.networking.GameClient
import family.chaos.networking.GameConnection
import family.chaos.networking.GameHost
import family.chaos.networking.LanScan
import family.chaos.networking.Link
import family.chaos.platform.FoundGame
import family.chaos.platform.LocalNetwork
import family.chaos.platform.SavedSession
import family.chaos.platform.Settings
import family.chaos.platform.SettingsStore
import family.chaos.platform.SoundPlayer
import family.chaos.platform.Speaker
import family.chaos.protocol.PauseReason
import family.chaos.protocol.Phase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

enum class Screen { HOME, JOIN, SETTINGS, SESSION }

/** All minigames of the app. Add new ones here and in ui/games/GameUis.kt. */
val minigames = MinigameRegistry(listOf(RollingBall(), AnimalChaos(), Orchestra(), Freestyle()))

class AppModel(app: Application) : AndroidViewModel(app) {
    private val store = SettingsStore(app)
    private val saved = SavedSession(app)
    val network = LocalNetwork(app)
    val sounds = SoundPlayer(app, viewModelScope)
    val speaker = Speaker(app, app.resources.configuration.locales[0])

    val settings: StateFlow<Settings> = store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())
    val screen = MutableStateFlow(Screen.HOME)
    val host = MutableStateFlow<GameHost?>(null)
    val connection = MutableStateFlow<GameConnection?>(null)
    val unfinished = MutableStateFlow<SessionState?>(null)

    /** A string resource to show as a message, or null. */
    val problem = MutableStateFlow<Int?>(null)
    private var watcher: Job? = null

    /** This phone's own address, kept up to date while creating or joining. */
    val address = MutableStateFlow<String?>(null)
    private val scanned = MutableStateFlow<List<FoundGame>>(emptyList())
    private var scanner: Job? = null
    private var announcer: Job? = null

    /** Games from both kinds of search, each once. */
    val found: StateFlow<List<FoundGame>> = combine(scanned, network.found) { a, b -> (a + b).distinctBy { it.address } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        viewModelScope.launch {
            settings.collect {
                sounds.volume = it.sounds
                sounds.musicVolume = it.music
                speaker.volume = it.speech
            }
        }
        refreshUnfinished()
    }

    private fun refreshUnfinished() {
        viewModelScope.launch { unfinished.value = withContext(Dispatchers.IO) { saved.load() } }
    }

    fun change(update: (Settings) -> Settings) {
        viewModelScope.launch { store.update(update) }
    }

    // ---- entering and leaving a game --------------------------------------------------------------

    fun createGame(partners: Int = 0, resume: SessionState? = null) {
        if (host.value != null || connection.value != null) return
        val newHost = GameHost(minigames, hostName(), resume, saved::save)
        host.value = newHost
        viewModelScope.launch {
            try {
                newHost.start()
            } catch (_: IOException) {
                host.value = null
                withContext(Dispatchers.IO) { newHost.stop() }
                problem.value = R.string.port_taken
                return@launch
            }
            repeat(partners) { newHost.command(HostCommand.AddBot) }
            announce()
            enter(newHost.local, sendProfile = resume == null)
        }
    }

    private fun hostName(): String = settings.value.name.ifBlank { Build.MODEL }

    /** Announces the game, and again whenever the phone gets another address, such as from its hotspot. */
    private fun announce() {
        announcer?.cancel()
        announcer = viewModelScope.launch {
            var announced: String? = null
            while (true) {
                address.value = withContext(Dispatchers.IO) { Addresses.local() }
                if (address.value != null && address.value != announced) {
                    announced = address.value
                    network.announce(hostName(), announced)
                }
                delay(3_000)
            }
        }
    }

    fun search() {
        screen.value = Screen.JOIN
        network.stayOnWifi()
        startSearch()
    }

    private fun startSearch() {
        stopSearch()
        network.startSearch()
        scanner = viewModelScope.launch {
            while (true) {
                val own = withContext(Dispatchers.IO) { Addresses.all() }
                address.value = own.firstOrNull()
                scanned.value = LanScan.find(own).map { FoundGame(it.address, it.info.name, it.address, family.chaos.protocol.Protocol.PORT) }
                delay(2_000)
            }
        }
    }

    private fun stopSearch() {
        scanner?.cancel()
        scanner = null
        scanned.value = emptyList()
        network.stopSearch()
    }

    fun join(address: String, port: Int) {
        if (connection.value != null) return
        stopSearch()
        val client = GameClient(address, port)
        client.connect()
        enter(client, sendProfile = true)
    }

    /** Returns false when [input] is neither a room number nor an address. */
    fun joinRoom(input: String): Boolean {
        val address = Addresses.resolve(input, Addresses.local()) ?: return false
        join(address, family.chaos.protocol.Protocol.PORT)
        return true
    }

    private fun enter(next: GameConnection, sendProfile: Boolean) {
        connection.value = next
        screen.value = Screen.SESSION
        watcher = viewModelScope.launch {
            val first = next.snapshot.filterNotNull().first()
            next.link.first { it == Link.Connected }
            if (sendProfile) {
                val own = first.devices.first { it.id == first.you }
                val mine = settings.value
                next.profile(mine.name, mine.avatar.ifEmpty { own.avatar }, mine.players)
            }
            next.snapshot.filterNotNull().collect { s ->
                if (s.phase == Phase.FINAL && s.achievements.any { it !in settings.value.awards }) {
                    change { it.copy(awards = it.awards + s.achievements) }
                }
            }
        }
    }

    fun leave() {
        watcher?.cancel()
        connection.value?.close()
        connection.value = null
        val old = host.value
        host.value = null
        announcer?.cancel()
        network.stopAnnouncing()
        stopSearch()
        network.leaveWifi()
        speaker.quiet()
        sounds.music(false)
        screen.value = Screen.HOME
        if (old != null) {
            saved.clear()
            unfinished.value = null
            viewModelScope.launch(Dispatchers.IO) {
                old.stop()
                saved.clear()
            }
        }
    }

    fun home() {
        stopSearch()
        network.leaveWifi()
        screen.value = Screen.HOME
    }

    // ---- app in the background ------------------------------------------------------------------------

    fun toBackground() {
        speaker.quiet()
        sounds.music(false)
        stopSearch()
        host.value?.command(HostCommand.Pause(PauseReason.HOST_AWAY))
    }

    fun toForeground() {
        if (screen.value == Screen.JOIN) startSearch()
        val h = host.value ?: return
        if (h.local.snapshot.value?.paused == PauseReason.HOST_AWAY) h.command(HostCommand.Resume)
    }

    fun knock(strength: Float) = sounds.play(Sound.KNOCK, strength)

    override fun onCleared() {
        network.stopAnnouncing()
        network.stopSearch()
        speaker.release()
        sounds.release()
        connection.value?.close()
        // The saved game stays, so it can be continued.
        host.value?.let { h -> Thread { h.stop() }.start() }
    }
}
