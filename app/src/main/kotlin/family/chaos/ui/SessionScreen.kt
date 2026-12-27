package family.chaos.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import family.chaos.R
import family.chaos.engine.HostCommand
import family.chaos.minigames
import family.chaos.networking.Link
import family.chaos.protocol.GameMode
import family.chaos.protocol.PauseReason
import family.chaos.protocol.Phase
import family.chaos.protocol.RejectReason
import family.chaos.protocol.Snapshot
import family.chaos.ui.games.GameScope
import family.chaos.ui.games.gameUis

/** Everything between joining and leaving. [command] is null on guest phones. */
@Composable
fun SessionScreen(
    snapshot: Snapshot?,
    link: Link,
    address: String?,
    scope: GameScope?,
    say: (String) -> Unit,
    onProfile: (String, String, Int) -> Unit,
    onReady: (Boolean) -> Unit,
    command: ((HostCommand) -> Unit)?,
    onLeave: () -> Unit,
) {
    var asking by remember { mutableStateOf(false) }
    BackHandler { asking = true }

    Box(Modifier.fillMaxSize()) {
        if (snapshot == null || scope == null) {
            Page(centered = true) {
                Emoji("📶", 80.dp)
                Title(stringResource(R.string.connecting))
                QuietButton(stringResource(R.string.cancel), onClick = onLeave)
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Bar(snapshot, say, onLeave = { asking = true }, onPause = command?.let { { it(HostCommand.Pause(PauseReason.HOST)) } })
                Box(Modifier.weight(1f)) {
                    when (snapshot.phase) {
                        Phase.LOBBY -> LobbyScreen(snapshot, address, onProfile, onReady, command)
                        Phase.INTRO -> Intro(snapshot, scope.calm, say, onReady, command)
                        Phase.PLAYING -> snapshot.game?.let { game -> gameUis[snapshot.gameId]?.screen?.invoke(scope, game) }
                        Phase.RESULT -> Result(snapshot, command)
                        Phase.FINAL -> Final(snapshot, scope.calm, command, onLeave)
                    }
                }
            }
        }
        when {
            link is Link.Closed -> Cover("👋", stringResource(link.message(snapshot != null)), null) {
                BigButton(stringResource(R.string.home), onClick = onLeave)
            }
            link == Link.Reconnecting -> Cover("📶", stringResource(R.string.lost), stringResource(R.string.lost_text)) {
                QuietButton(stringResource(R.string.leave_game), onClick = onLeave)
            }
            snapshot?.paused != null -> Cover(
                "☕", stringResource(R.string.pause),
                stringResource(if (snapshot.paused == PauseReason.HOST_AWAY && command == null) R.string.host_away else R.string.paused_text),
            ) {
                if (command != null) {
                    BigButton(stringResource(R.string.resume), icon = "▶️") { command(HostCommand.Resume) }
                    QuietButton(stringResource(R.string.repeat_round), icon = "🔄") { command(HostCommand.Repeat) }
                    QuietButton(stringResource(R.string.skip_round), icon = "⏭️") { command(HostCommand.Skip) }
                    QuietButton(stringResource(R.string.end_game), icon = "🏠") { command(HostCommand.BackToLobby) }
                }
            }
        }
    }

    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(stringResource(if (command != null) R.string.end_game else R.string.leave_game)) },
            confirmButton = { TextButton({ asking = false; onLeave() }) { Text(stringResource(if (command != null) R.string.end_game else R.string.leave_game)) } },
            dismissButton = { TextButton({ asking = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private fun Link.Closed.message(wasIn: Boolean) = when (reason) {
    RejectReason.REMOVED -> R.string.removed
    RejectReason.FULL -> R.string.full
    RejectReason.VERSION -> R.string.version
    RejectReason.CLOSED -> R.string.closed
    RejectReason.INVALID, null -> if (wasIn) R.string.closed else R.string.unreachable
}

@Composable
private fun Bar(s: Snapshot, say: (String) -> Unit, onLeave: () -> Unit, onPause: (() -> Unit)?) = Row(
    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    val inRound = s.phase == Phase.INTRO || s.phase == Phase.PLAYING
    if (s.phase == Phase.LOBBY || s.phase == Phase.FINAL) RoundButton("🏠", stringResource(R.string.leave_game), onClick = onLeave)
    Emoji(s.devices.find { it.id == s.you }?.avatar.orEmpty(), 30.dp)
    Text(
        if (s.phase == Phase.LOBBY || s.phase == Phase.FINAL) stringResource(R.string.app_name) else stringResource(R.string.round_of, s.round + 1, s.config.rounds),
        Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
    )
    val words = spokenHelp(s)
    RoundButton("👂", stringResource(R.string.read_again)) { say(words) }
    if (onPause != null && inRound) RoundButton("⏸️", stringResource(R.string.pause), onClick = onPause)
}

@Composable
private fun spokenHelp(s: Snapshot): String = when (s.phase) {
    Phase.LOBBY -> stringResource(R.string.wait_start)
    Phase.INTRO, Phase.PLAYING -> gameUis[s.gameId]?.let { stringResource(it.how) }.orEmpty()
    Phase.RESULT -> stringResource(R.string.round_done) + " " + stringResource(R.string.total, s.totalStars)
    Phase.FINAL -> stringResource(R.string.final_title) + " " + stringResource(R.string.total, s.totalStars)
}

@Composable
private fun Cover(icon: String, title: String, text: String?, buttons: @Composable () -> Unit) =
    // Swallows touches, so nothing underneath can be pressed by accident.
    Box(Modifier.fillMaxSize().background(Palette.ground).pointerInput(Unit) {}) {
        Page(centered = true) {
            Emoji(icon, 88.dp)
            Title(title)
            text?.let { Body(it) }
            buttons()
        }
    }

/** A short bounce, or nothing at all when less motion is wanted. */
@Composable
private fun Modifier.pop(calm: Boolean, key: Any?): Modifier {
    if (calm) return this
    val size = remember(key) { Animatable(0.7f) }
    LaunchedEffect(key) { size.animateTo(1f) }
    return scale(size.value)
}

@Composable
private fun Intro(s: Snapshot, calm: Boolean, say: (String) -> Unit, onReady: (Boolean) -> Unit, command: ((HostCommand) -> Unit)?) {
    val ui = gameUis[s.gameId] ?: return
    val me = s.devices.first { it.id == s.you }
    val words = stringResource(ui.name) + ". " + stringResource(ui.how)
    // Only the host reads this out by itself, otherwise all phones would talk at once.
    if (command != null) LaunchedEffect(s.stage) { say(words) }
    Page(centered = true) {
        Emoji(minigames[s.gameId.orEmpty()]?.icon ?: "🎲", 110.dp, Modifier.pop(calm, s.stage))
        Title(stringResource(ui.name))
        Body(stringResource(ui.how))
        if (me.players > 1) CardBox { Body("🤝 " + stringResource(R.string.person, s.person), Modifier.fillMaxWidth()) }
        ReadyButton(me.ready, onReady)
        if (command != null && me.ready) QuietButton(stringResource(R.string.start_anyway), icon = "▶️") { command(HostCommand.Begin) }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            s.devices.filter { it.connected }.take(8).forEach { Emoji(it.avatar + if (it.ready) "✅" else "⏳", 20.dp) }
        }
    }
}

@Composable
private fun Result(s: Snapshot, command: ((HostCommand) -> Unit)?) = Page(centered = true) {
    Title(stringResource(R.string.round_done))
    StarRow(s.roundStars?.get(s.you) ?: 1)
    Body(stringResource(R.string.total, s.totalStars))
    Ranking(s)
    if (command != null) {
        BigButton(stringResource(R.string.next), icon = "▶️") { command(HostCommand.Next) }
        QuietButton(stringResource(R.string.repeat_round), icon = "🔄") { command(HostCommand.Repeat) }
    } else {
        Body(stringResource(R.string.wait_host), soft = true)
    }
}

@Composable
private fun Final(s: Snapshot, calm: Boolean, command: ((HostCommand) -> Unit)?, onLeave: () -> Unit) = Page(centered = true) {
    Emoji("🎉", 110.dp, Modifier.pop(calm, s.stage))
    Title(stringResource(R.string.final_title))
    Body(stringResource(R.string.total, s.totalStars))
    Ranking(s)
    if (s.achievements.isNotEmpty()) CardBox { s.achievements.forEach { Award(it) } }
    if (command != null) BigButton(stringResource(R.string.again), icon = "🎲") { command(HostCommand.BackToLobby) }
    QuietButton(stringResource(R.string.home), icon = "🏠", onClick = onLeave)
}

/** Only in team mode: playing together has no order. */
@Composable
private fun Ranking(s: Snapshot) {
    if (s.config.mode != GameMode.TEAMS) return
    CardBox {
        s.devices.sortedByDescending { it.stars }.forEach { d ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Emoji(d.avatar, 30.dp)
                Text(d.title(), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text("⭐ ${d.stars}", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
