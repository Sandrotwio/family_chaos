package family.chaos.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import family.chaos.R
import family.chaos.engine.HostCommand
import family.chaos.minigames
import family.chaos.networking.Addresses
import family.chaos.protocol.Avatars
import family.chaos.protocol.DeviceView
import family.chaos.protocol.Difficulty
import family.chaos.protocol.GameConfig
import family.chaos.protocol.GameMode
import family.chaos.protocol.Protocol
import family.chaos.protocol.Snapshot
import family.chaos.ui.games.gameUis

/** [command] is null on guest phones. [address] is this phone's own address, for the host only. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LobbyScreen(
    s: Snapshot,
    address: String?,
    onProfile: (name: String, avatar: String, players: Int) -> Unit,
    onReady: (Boolean) -> Unit,
    command: ((HostCommand) -> Unit)?,
) {
    val me = s.devices.first { it.id == s.you }
    val present = s.devices.count { it.connected }
    val playable = minigames.playable(present).any { it.id in s.config.games }
    Page {
        if (command != null) Invitation(address)
        CardBox {
            s.devices.forEach { d ->
                DeviceRow(d, onRemove = if (command != null && !d.host) ({ command(HostCommand.Remove(d.id)) }) else null)
            }
        }
        if (command != null) {
            if (!playable) Body(stringResource(R.string.need_players), soft = true)
            BigButton(stringResource(R.string.start_game), icon = "🎲", enabled = playable) { command(HostCommand.Start) }
            QuietButton(stringResource(R.string.add_partner), icon = "🎯") { command(HostCommand.AddBot) }
            Customise(s.config) { command(HostCommand.Configure(it)) }
        } else {
            ReadyButton(me.ready, onReady)
            Body(stringResource(R.string.wait_start), soft = true)
        }
        ProfileCard(me, s.devices, onProfile)
    }
}

@Composable
fun ReadyButton(ready: Boolean, onReady: (Boolean) -> Unit) =
    if (ready) {
        BigButton("✓ " + stringResource(R.string.is_ready), color = Palette.leaf) { onReady(false) }
    } else {
        BigButton(stringResource(R.string.ready)) { onReady(true) }
    }

@Composable
private fun Invitation(address: String?) = CardBox {
    if (address == null) {
        Text(stringResource(R.string.no_wifi), style = MaterialTheme.typography.titleMedium, color = Palette.berry)
        return@CardBox
    }
    val url = "http://$address:${Protocol.PORT}"
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        val code = remember(url) { qrCode(url) }
        Image(code.asImageBitmap(), stringResource(R.string.qr), Modifier.size(132.dp), filterQuality = FilterQuality.None)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.room, Addresses.roomNumber(address)), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.join_app))
        }
    }
    Text(stringResource(R.string.join_browser))
    Text(url, color = Palette.soft)
}

fun qrCode(text: String): Bitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0)
    val pixels = IntArray(matrix.width * matrix.height) { if (matrix[it % matrix.width, it / matrix.width]) 0xFF1B2A41.toInt() else 0xFFFFFFFF.toInt() }
    return Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
}

@Composable
private fun DeviceRow(d: DeviceView, onRemove: (() -> Unit)?) = Row(
    Modifier.fillMaxWidth().alpha(if (d.connected) 1f else 0.5f),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    Row(Modifier.weight(1f).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Emoji(d.avatar, 34.dp)
        Column(Modifier.weight(1f)) {
            Text(d.title(), style = MaterialTheme.typography.titleMedium)
            val state = when {
                d.bot -> R.string.practice_partner
                !d.connected -> R.string.away
                d.ready -> R.string.state_ready
                else -> R.string.state_waiting
            }
            Text(stringResource(state), color = Palette.soft)
        }
        Text("👤 ${d.players}")
        Emoji(if (!d.connected) "📶" else if (d.ready) "✅" else "⏳", 24.dp)
    }
    onRemove?.let { RoundButton("✖️", stringResource(R.string.remove) + " " + d.title(), color = Palette.ground, onClick = it) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileCard(me: DeviceView, all: List<DeviceView>, onProfile: (String, String, Int) -> Unit) = CardBox {
    val focus = LocalFocusManager.current
    // Local while typing; the host answers with the cleaned-up name.
    var name by rememberSaveable(me.id) { mutableStateOf(me.name) }
    OutlinedTextField(
        name, { name = it.take(16); onProfile(name, me.avatar, me.players) }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(stringResource(R.string.name)) },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.people), Modifier.weight(1f))
        Stepper("${me.players}", { onProfile(name, me.avatar, (me.players - 1).coerceAtLeast(1)) }, { onProfile(name, me.avatar, me.players + 1) })
    }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 5) {
        Avatars.all.forEach { avatar ->
            val taken = all.any { it.id != me.id && it.avatar == avatar }
            Pick(avatar, avatarName(avatar), avatar == me.avatar, !taken) { onProfile(name, avatar, me.players) }
        }
    }
}

@Composable
private fun Pick(icon: String, label: String, chosen: Boolean, enabled: Boolean, onClick: () -> Unit) = Surface(
    onClick = onClick, enabled = enabled, shape = RoundedCornerShape(16.dp), color = Palette.ground,
    border = if (chosen) BorderStroke(4.dp, Palette.ink) else null,
    modifier = Modifier.size(56.dp).alpha(if (enabled) 1f else 0.25f).semantics { contentDescription = label; selected = chosen },
) { Box(contentAlignment = Alignment.Center) { Emoji(icon, 30.dp) } }

@Composable
private fun Customise(config: GameConfig, onChange: (GameConfig) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    QuietButton(stringResource(R.string.customise), icon = if (open) "🔼" else "🔽") { open = !open }
    if (!open) return
    CardBox {
        Text(stringResource(R.string.games), style = MaterialTheme.typography.titleMedium)
        minigames.all.forEach { game ->
            val on = game.id in config.games
            Option("${game.icon}  " + stringResource(gameUis.getValue(game.id).name), on) {
                val next = minigames.all.map { it.id }.filter { if (it == game.id) !on else it in config.games }
                if (next.isNotEmpty()) onChange(config.copy(games = next))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.rounds), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Stepper("${config.rounds}", { onChange(config.copy(rounds = config.rounds - 1)) }, { onChange(config.copy(rounds = config.rounds + 1)) })
        }
        Text(stringResource(R.string.difficulty), style = MaterialTheme.typography.titleMedium)
        Options(Difficulty.entries, config.difficulty, {
            when (it) {
                Difficulty.EASY -> R.string.easy
                Difficulty.NORMAL -> R.string.normal
                Difficulty.ADVANCED -> R.string.advanced
            }
        }) { onChange(config.copy(difficulty = it)) }
        Text(stringResource(R.string.mode), style = MaterialTheme.typography.titleMedium)
        Options(GameMode.entries, config.mode, {
            when (it) {
                GameMode.COOPERATIVE -> R.string.cooperative
                GameMode.TEAMS -> R.string.teams
                GameMode.CHAOS -> R.string.chaos
            }
        }) { onChange(config.copy(mode = it)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Options(all: List<T>, chosen: T, label: (T) -> Int, onChoose: (T) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        all.forEach { Option(stringResource(label(it)), it == chosen) { onChoose(it) } }
    }

@Composable
private fun Option(text: String, chosen: Boolean, onClick: () -> Unit) = Surface(
    onClick = onClick, shape = RoundedCornerShape(16.dp), color = if (chosen) Palette.sun else Palette.ground,
    modifier = Modifier.heightIn(min = 52.dp).semantics { selected = chosen },
) {
    // The tick keeps the choice visible without colour.
    Text((if (chosen) "✓ " else "") + text, Modifier.padding(horizontal = 16.dp, vertical = 14.dp), style = MaterialTheme.typography.titleMedium)
}
