package family.chaos

import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import family.chaos.audio.Sound
import family.chaos.networking.Addresses
import family.chaos.networking.GameConnection
import family.chaos.networking.GameHost
import family.chaos.networking.Link
import family.chaos.protocol.CueKind
import family.chaos.protocol.Phase
import family.chaos.ui.FamilyTheme
import family.chaos.ui.HomeScreen
import family.chaos.ui.JoinScreen
import family.chaos.ui.SessionScreen
import family.chaos.ui.SettingsScreen
import family.chaos.ui.games.GameScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val model: AppModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FamilyTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { App(model) }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        model.toForeground()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) model.toBackground()
    }
}

@Composable
private fun App(model: AppModel) {
    val screen by model.screen.collectAsStateWithLifecycle()
    val settings by model.settings.collectAsStateWithLifecycle()
    val problem by model.problem.collectAsStateWithLifecycle()

    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        when (screen) {
            Screen.HOME -> {
                val unfinished by model.unfinished.collectAsStateWithLifecycle()
                HomeScreen(
                    canContinue = unfinished != null,
                    onContinue = { model.createGame(resume = unfinished) },
                    onCreate = { model.createGame() },
                    onJoin = model::search,
                    onPractice = { model.createGame(partners = 2) },
                    onSettings = { model.screen.value = Screen.SETTINGS },
                )
            }
            Screen.JOIN -> {
                BackHandler(onBack = model::home)
                val found by model.network.found.collectAsStateWithLifecycle()
                JoinScreen(found, { model.join(it.address, it.port) }, model::joinRoom, model::home)
            }
            Screen.SETTINGS -> {
                BackHandler(onBack = model::home)
                val speech by model.speaker.available.collectAsStateWithLifecycle()
                val sample = stringResource(R.string.your_turn)
                SettingsScreen(settings, speech, model::change, { model.sounds.play(Sound.GOOD) }, { model.speaker.say(sample) }, model::home)
            }
            Screen.SESSION -> {
                val connection by model.connection.collectAsStateWithLifecycle()
                val host by model.host.collectAsStateWithLifecycle()
                connection?.let { Session(model, it, host) }
            }
        }
    }

    problem?.let { text ->
        AlertDialog(
            onDismissRequest = { model.problem.value = null },
            text = { Text(stringResource(text)) },
            confirmButton = { TextButton({ model.problem.value = null }) { Text(stringResource(R.string.back)) } },
        )
    }
}

@Composable
private fun Session(model: AppModel, connection: GameConnection, host: GameHost?) {
    val snapshot by connection.snapshot.collectAsStateWithLifecycle()
    val link by connection.link.collectAsStateWithLifecycle()
    val settings by model.settings.collectAsStateWithLifecycle()
    val view = LocalView.current
    val s = snapshot

    DisposableEffect(Unit) {
        val window = (view.context as? android.app.Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    // Music comes from one phone only and stops when people need to listen.
    val music = host != null && s?.phase == Phase.LOBBY && settings.music > 0
    LaunchedEffect(music) { model.sounds.music(music) }

    val cue = s?.cue
    var heard by remember { mutableStateOf(cue?.id) }
    LaunchedEffect(cue?.id) {
        if (cue == null || cue.id == heard) return@LaunchedEffect
        heard = cue.id
        model.sounds.play(
            when (cue.kind) {
                CueKind.GOOD -> Sound.GOOD
                CueKind.TRY_AGAIN -> Sound.TRY_AGAIN
                CueKind.TRANSFER -> Sound.TRANSFER
                CueKind.CELEBRATE -> Sound.CELEBRATE
            },
        )
        if (settings.vibration) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    // The address changes when the hotspot or another Wi-Fi is switched on.
    var address by remember { mutableStateOf<String?>(null) }
    if (host != null && s?.phase == Phase.LOBBY) {
        LaunchedEffect(Unit) {
            while (true) {
                address = withContext(Dispatchers.IO) { Addresses.local() }
                delay(3_000)
            }
        }
    }

    val scope = s?.let {
        GameScope(
            snapshot = it,
            frozen = it.paused != null || link != Link.Connected,
            calm = settings.calm,
            touchBall = settings.touchBall,
            setTouchBall = { on -> model.change { c -> c.copy(touchBall = on) } },
            say = model.speaker::say,
            play = model.sounds::play,
            sendJson = { action -> connection.action(it.stage, action) },
        )
    }
    SessionScreen(
        snapshot = s,
        link = link,
        address = address,
        scope = scope,
        say = model.speaker::say,
        onProfile = { name, avatar, players ->
            model.change { it.copy(name = name.trim(), avatar = avatar, players = players.coerceIn(1, 10)) }
            connection.profile(name, avatar, players)
        },
        onReady = connection::ready,
        command = host?.let { it::command },
        onLeave = model::leave,
    )
}
