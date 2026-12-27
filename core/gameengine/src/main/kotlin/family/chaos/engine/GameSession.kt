package family.chaos.engine

import family.chaos.protocol.Achievement
import family.chaos.protocol.Avatars
import family.chaos.protocol.ClientMessage
import family.chaos.protocol.Cue
import family.chaos.protocol.CueKind
import family.chaos.protocol.DeviceView
import family.chaos.protocol.GameConfig
import family.chaos.protocol.GameMode
import family.chaos.protocol.PauseReason
import family.chaos.protocol.Phase
import family.chaos.protocol.Protocol
import family.chaos.protocol.RejectReason
import family.chaos.protocol.Snapshot
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlin.random.Random

@Serializable
data class Device(
    val id: String,
    val token: String,
    val avatar: String,
    val name: String = "",
    val players: Int = 1,
    val ready: Boolean = false,
    val connected: Boolean = true,
    val host: Boolean = false,
    val bot: Boolean = false,
    val stars: Int = 0,
    val lastSeq: Long = 0,
    val acted: Boolean = false,
)

@Serializable
data class SessionState(
    val sessionId: String,
    val devices: List<Device>,
    val config: GameConfig,
    val phase: Phase = Phase.LOBBY,
    val paused: PauseReason? = null,
    val round: Int = 0,
    val stage: Int = 0,
    val playlist: List<String> = emptyList(),
    val game: JsonElement? = null,
    val roundStars: Map<String, Int>? = null,
    val history: List<RoundRecord> = emptyList(),
    val achievements: List<Achievement> = emptyList(),
    /** Milliseconds actually played in this session. Stands still while paused. */
    val playTime: Long = 0,
)

@Serializable
data class RoundRecord(val gameId: String, val stars: Map<String, Int>)

sealed interface HostCommand {
    data class Configure(val config: GameConfig) : HostCommand
    data object Start : HostCommand
    /** Leaves the instructions even if somebody is not ready yet. */
    data object Begin : HostCommand
    data class Pause(val reason: PauseReason) : HostCommand
    data object Resume : HostCommand
    data object Repeat : HostCommand
    data object Skip : HostCommand
    data object Next : HostCommand
    data object BackToLobby : HostCommand
    data class Remove(val deviceId: String) : HostCommand
    data object AddBot : HostCommand
}

sealed interface JoinResult {
    data class Joined(val device: Device) : JoinResult
    data class Refused(val reason: RejectReason) : JoinResult
}

/**
 * The one authoritative game. Not thread safe: the host calls it from a single coroutine.
 * Every method returns quickly and never throws on bad input from other devices.
 */
class GameSession(
    private val registry: MinigameRegistry,
    private val random: Random,
    private val newId: () -> String,
    private val clock: () -> Long,
    restored: SessionState? = null,
) {
    var state: SessionState = restored?.afterRestore() ?: SessionState(
        sessionId = newId(),
        devices = emptyList(),
        config = GameConfig(games = registry.all.map { it.id }.take(DEFAULT_GAMES)),
    )
        private set

    /** Goes up with every visible change. */
    var revision = 0L
        private set

    private var cue: Cue? = null
    private var cueFor: Set<String>? = null
    private var lastTick = clock()
    private val nextBotMove = mutableMapOf<String, Long>()

    // ---- devices -------------------------------------------------------------------------

    fun join(hello: ClientMessage.Hello, host: Boolean = false): JoinResult {
        if (hello.version != Protocol.VERSION) return JoinResult.Refused(RejectReason.VERSION)
        if (hello.sessionId == state.sessionId) {
            val known = state.devices.find { it.id == hello.deviceId }
            if (known != null && known.token == hello.token) {
                setConnected(known.id, true)
                return JoinResult.Joined(device(known.id)!!)
            }
        }
        if (state.devices.size >= MAX_PEOPLE || peopleWithout(null) >= MAX_PEOPLE) {
            return JoinResult.Refused(RejectReason.FULL)
        }
        val device = Device(id = newId(), token = newId(), avatar = freeAvatar(null), host = host, ready = host)
        update { copy(devices = devices + device) }
        playersChanged()
        return JoinResult.Joined(device)
    }

    fun setConnected(id: String, connected: Boolean) {
        val device = device(id) ?: return
        if (device.connected == connected) return
        updateDevice(id) { copy(connected = connected) }
        playersChanged()
        if (state.phase == Phase.INTRO) beginIfAllReady()
    }

    private fun remove(id: String) {
        val device = device(id) ?: return
        if (device.host) return
        update { copy(devices = devices.filterNot { it.id == id }) }
        playersChanged()
        if (state.phase == Phase.INTRO) beginIfAllReady()
    }

    // ---- messages from devices --------------------------------------------------------------

    fun handle(from: String, message: ClientMessage) {
        val device = device(from) ?: return
        when (message) {
            is ClientMessage.Hello, is ClientMessage.Ping -> Unit
            ClientMessage.Leave -> if (state.phase == Phase.LOBBY) remove(from) else setConnected(from, false)
            is ClientMessage.Profile -> if (accept(device, message.seq)) profile(device, message)
            is ClientMessage.Ready -> if (accept(device, message.seq)) {
                updateDevice(from) { copy(ready = message.ready) }
                if (state.phase == Phase.INTRO) beginIfAllReady()
            }
            is ClientMessage.Action -> if (accept(device, message.seq)) {
                if (state.phase == Phase.PLAYING && state.paused == null && message.stage == state.stage) {
                    current()?.action(from, message.action)
                }
            }
        }
    }

    /** Sequence numbers only go up, so a message that arrives twice is used once. */
    private fun accept(device: Device, seq: Long): Boolean {
        if (seq <= device.lastSeq) return false
        state = state.copy(devices = state.devices.map { if (it.id == device.id) it.copy(lastSeq = seq) else it })
        return true
    }

    private fun profile(device: Device, message: ClientMessage.Profile) {
        val room = MAX_PEOPLE - peopleWithout(device.id)
        val avatar = message.avatar.takeIf { wanted ->
            wanted in Avatars.all && state.devices.none { it.id != device.id && it.avatar == wanted }
        } ?: device.avatar
        updateDevice(device.id) {
            copy(
                name = message.name.filterNot { it.isISOControl() }.trim().take(MAX_NAME),
                avatar = avatar,
                players = message.players.coerceIn(1, room.coerceIn(1, MAX_PER_DEVICE)),
            )
        }
    }

    // ---- commands from the host ---------------------------------------------------------------

    fun command(command: HostCommand) {
        when (command) {
            is HostCommand.Configure -> if (state.phase == Phase.LOBBY) configure(command.config)
            HostCommand.Start -> if (canStart()) start()
            HostCommand.Begin -> if (state.phase == Phase.INTRO) begin()
            is HostCommand.Pause -> if (state.phase == Phase.INTRO || state.phase == Phase.PLAYING) {
                if (state.paused == null) update { copy(paused = command.reason) }
            }
            HostCommand.Resume -> if (state.paused != null) {
                update { copy(paused = null) }
                if (state.phase == Phase.INTRO) beginIfAllReady()
            }
            HostCommand.Repeat -> repeatRound()
            HostCommand.Skip -> if (state.phase == Phase.INTRO) advance() else if (state.phase == Phase.PLAYING) finishRound()
            HostCommand.Next -> if (state.phase == Phase.RESULT) advance()
            HostCommand.BackToLobby -> toLobby()
            is HostCommand.Remove -> remove(command.deviceId)
            HostCommand.AddBot -> addBot()
        }
    }

    fun canStart(): Boolean = state.phase == Phase.LOBBY && chosenGames().isNotEmpty()

    private fun chosenGames(): List<String> {
        val playable = registry.playable(state.devices.count { it.connected }).map { it.id }
        return state.config.games.filter { it in playable }
    }

    private fun configure(config: GameConfig) {
        val games = config.games.distinct().filter { registry[it] != null }
        if (games.isEmpty()) return
        update { copy(config = config.copy(games = games, rounds = config.rounds.coerceIn(1, MAX_ROUNDS))) }
    }

    private fun start() {
        val games = chosenGames()
        val playlist = List(state.config.rounds) { index ->
            if (state.config.mode == GameMode.CHAOS) "" else games[index % games.size]
        }.toMutableList()
        if (state.config.mode == GameMode.CHAOS) {
            // Random, but never the same game twice in a row when there is a choice.
            for (i in playlist.indices) {
                playlist[i] = games.filter { games.size == 1 || i == 0 || it != playlist[i - 1] }.random(random)
            }
        }
        update {
            copy(
                // Absent devices from the lobby would only be dead weight in the game.
                devices = devices.filter { it.connected }.map { it.copy(stars = 0, acted = false) },
                playlist = playlist, round = 0, history = emptyList(), achievements = emptyList(), roundStars = null,
            )
        }
        intro()
    }

    private fun intro() {
        update {
            copy(
                phase = Phase.INTRO, stage = stage + 1, game = null, roundStars = null, paused = null,
                devices = devices.map { it.copy(ready = it.bot) },
            )
        }
    }

    private fun beginIfAllReady() {
        if (state.paused != null) return
        val present = state.devices.filter { it.connected }
        if (present.isNotEmpty() && present.all { it.ready }) begin()
    }

    private fun begin() {
        val game = game() ?: return
        update { copy(phase = Phase.PLAYING, paused = null, game = Running(game, null).create()) }
    }

    private fun repeatRound() {
        when (state.phase) {
            Phase.INTRO, Phase.PLAYING -> intro()
            Phase.RESULT -> {
                val last = state.history.lastOrNull() ?: return
                update {
                    copy(
                        history = history.dropLast(1),
                        devices = devices.map { it.copy(stars = it.stars - (last.stars[it.id] ?: 0)) },
                    )
                }
                intro()
            }
            Phase.LOBBY, Phase.FINAL -> Unit
        }
    }

    private fun finishRound() {
        val gameId = state.playlist.getOrNull(state.round) ?: return
        val stars = current()?.stars().orEmpty().mapValues { it.value.coerceIn(1, MAX_STARS) }
        update {
            copy(
                phase = Phase.RESULT, paused = null, roundStars = stars,
                devices = devices.map { it.copy(stars = it.stars + (stars[it.id] ?: 0)) },
                history = history + RoundRecord(gameId, stars),
            )
        }
        cue(CueKind.CELEBRATE, null)
    }

    private fun advance() {
        if (state.round + 1 < state.playlist.size) {
            update { copy(round = round + 1) }
            intro()
        } else {
            update { copy(phase = Phase.FINAL, game = null, paused = null, achievements = earned()) }
            cue(CueKind.CELEBRATE, null)
        }
    }

    private fun earned(): List<Achievement> = buildList {
        val people = state.devices.filterNot { it.bot }
        fun mastered(id: String) = state.history.any { it.gameId == id && it.stars.isNotEmpty() && it.stars.values.average() >= 2.5 }
        if (mastered("animalchaos")) add(Achievement.ANIMAL_EXPERTS)
        if (mastered("rollingball")) add(Achievement.BALL_MASTERS)
        if (mastered("orchestra")) add(Achievement.FAMILY_ORCHESTRA)
        if (state.history.isNotEmpty() && state.history.all { r -> r.stars.isNotEmpty() && r.stars.values.all { it == MAX_STARS } }) {
            add(Achievement.PERFECT_TEAMWORK)
        }
        if (people.isNotEmpty() && people.all { it.acted }) add(Achievement.EVERYONE_PARTICIPATED)
    }

    private fun toLobby() {
        update {
            copy(
                phase = Phase.LOBBY, stage = stage + 1, game = null, paused = null, round = 0, playlist = emptyList(),
                roundStars = null, achievements = emptyList(), history = emptyList(),
                devices = devices.map { it.copy(ready = it.host || it.bot, stars = 0) },
            )
        }
    }

    private fun addBot() {
        if (state.phase != Phase.LOBBY || peopleWithout(null) >= MAX_PEOPLE) return
        val bot = Device(id = newId(), token = newId(), avatar = freeAvatar(null), bot = true, ready = true)
        update { copy(devices = devices + bot) }
    }

    // ---- time ----------------------------------------------------------------------------------

    fun tick() {
        val wall = clock()
        val step = (wall - lastTick).coerceIn(0, MAX_TICK_MS)
        lastTick = wall
        if (state.phase != Phase.PLAYING || state.paused != null) return
        // Time passing alone is not a visible change, so the revision stays as it is.
        state = state.copy(playTime = state.playTime + step)
        val now = state.playTime
        current()?.tick()
        for (bot in state.devices.filter { it.bot }) {
            if (state.phase != Phase.PLAYING) return
            if (now >= (nextBotMove[bot.id] ?: 0)) {
                nextBotMove[bot.id] = now + BOT_PACE_MS + random.nextLong(BOT_PACE_MS)
                current()?.bot(bot.id)
            }
        }
    }

    // ---- running minigame -----------------------------------------------------------------------

    private fun game(): Minigame<*, *>? = state.playlist.getOrNull(state.round)?.let { registry[it] }

    private fun current(): Running<*, *>? {
        val json = state.game ?: return null
        return game()?.let { running(it, json) }
    }

    private fun <S : Any, A : Any> running(game: Minigame<S, A>, json: JsonElement): Running<S, A> =
        Running(game, Protocol.json.decodeFromJsonElement(game.stateSerializer, json))

    private fun context() = RoundContext(
        players = state.devices.map { Player(it.id, it.connected, it.bot) },
        difficulty = state.config.difficulty,
        round = state.round,
        now = state.playTime,
        random = random,
    )

    /** Pairs a minigame with its decoded state, so the types line up in one place. */
    private inner class Running<S : Any, A : Any>(val game: Minigame<S, A>, val value: S?) {
        fun create(): JsonElement = encode(game.create(context()))

        fun action(from: String, json: JsonElement) {
            val action = try {
                Protocol.json.decodeFromJsonElement(game.actionSerializer, json)
            } catch (_: IllegalArgumentException) {
                return
            }
            perform(from, action)
        }

        fun bot(id: String) {
            game.botAction(value!!, id, context())?.let { perform(id, it) }
        }

        private fun perform(from: String, action: A) {
            val step = game.reduce(value!!, from, action, context())
            if (step.state != value && device(from)?.acted == false) updateDevice(from) { copy(acted = true) }
            apply(step)
        }

        fun tick() = apply(game.tick(value!!, context()))

        fun playersChanged() = apply(Step(game.onPlayersChanged(value!!, context())))

        fun stars() = game.stars(value!!, context())

        fun view(viewer: String) = game.view(value!!, viewer, context())

        private fun apply(step: Step<S>) {
            if (step.state != value) update { copy(game = encode(step.state)) }
            step.cue?.let { cue(it, step.cueFor) }
            if (game.isComplete(step.state)) finishRound()
        }

        private fun encode(state: S) = Protocol.json.encodeToJsonElement(game.stateSerializer, state)
    }

    // ---- output -----------------------------------------------------------------------------------

    fun snapshotFor(id: String): Snapshot? {
        val device = device(id) ?: return null
        return Snapshot(
            rev = revision,
            phase = state.phase,
            paused = state.paused,
            you = id,
            devices = state.devices.map {
                DeviceView(it.id, it.name, it.avatar, it.players, it.ready, it.connected, it.host, it.bot, it.stars)
            },
            config = state.config,
            round = state.round,
            gameId = state.playlist.getOrNull(state.round),
            stage = state.stage,
            person = state.round % device.players + 1,
            game = if (state.phase == Phase.PLAYING) current()?.view(id) else null,
            roundStars = state.roundStars,
            totalStars = state.devices.sumOf { it.stars },
            achievements = state.achievements,
            cue = cue?.takeIf { cueFor?.contains(id) ?: true },
        )
    }

    // ---- helpers -----------------------------------------------------------------------------------

    fun device(id: String) = state.devices.find { it.id == id }

    private fun playersChanged() {
        if (state.phase == Phase.PLAYING) current()?.playersChanged()
    }

    private fun cue(kind: CueKind, only: Set<String>?) {
        cue = Cue((cue?.id ?: 0) + 1, kind)
        cueFor = only
        revision++
    }

    private fun peopleWithout(id: String?) = state.devices.filter { it.id != id }.sumOf { it.players }

    private fun freeAvatar(id: String?) =
        Avatars.all.first { a -> state.devices.none { it.id != id && it.avatar == a } }

    private inline fun update(change: SessionState.() -> SessionState) {
        val next = state.change()
        if (next != state) {
            state = next
            revision++
        }
    }

    private inline fun updateDevice(id: String, change: Device.() -> Device) =
        update { copy(devices = devices.map { if (it.id == id) it.change() else it }) }

    /** After a restart nobody is connected yet, and the game waits until the host continues. */
    private fun SessionState.afterRestore() = copy(
        devices = devices.map { it.copy(connected = it.bot || it.host) },
        paused = if (phase == Phase.INTRO || phase == Phase.PLAYING) PauseReason.HOST else null,
    )

    companion object {
        const val MAX_PEOPLE = 20
        const val MAX_PER_DEVICE = 10
        const val MAX_ROUNDS = 12
        const val MAX_NAME = 16
        const val MAX_STARS = 3
        const val DEFAULT_GAMES = 3
        private const val MAX_TICK_MS = 500L
        private const val BOT_PACE_MS = 1_200L
    }
}
