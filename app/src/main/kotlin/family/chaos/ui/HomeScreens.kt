package family.chaos.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import family.chaos.R
import family.chaos.platform.FoundGame
import family.chaos.platform.Settings
import family.chaos.protocol.Achievement

@Composable
fun HomeScreen(canContinue: Boolean, onContinue: () -> Unit, onCreate: () -> Unit, onJoin: () -> Unit, onPractice: () -> Unit, onSettings: () -> Unit) =
    Page(centered = true) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("🦊", "🐼", "🐸", "🦉").forEach { Emoji(it, 58.dp) } }
        Title(stringResource(R.string.app_name))
        if (canContinue) BigButton(stringResource(R.string.continue_game), icon = "▶️", color = Palette.leaf, onClick = onContinue)
        BigButton(stringResource(R.string.create_game), Modifier.heightIn(min = 96.dp), "🎲", onClick = onCreate)
        BigButton(stringResource(R.string.join_game), Modifier.heightIn(min = 96.dp), "👋", onClick = onJoin)
        BigButton(stringResource(R.string.settings), Modifier.heightIn(min = 96.dp), "⚙️", color = Palette.card, onClick = onSettings)
        QuietButton(stringResource(R.string.practice), icon = "🎯", onClick = onPractice)
    }

@Composable
fun JoinScreen(found: List<FoundGame>, address: String?, onJoin: (FoundGame) -> Unit, onRoom: (String) -> Boolean, onBack: () -> Unit) {
    var room by rememberSaveable { mutableStateOf("") }
    var wrong by rememberSaveable { mutableStateOf(false) }
    val connect = { wrong = !onRoom(room) }
    Page {
        Title(stringResource(R.string.join_game))
        found.forEach { game -> BigButton(game.name, Modifier.heightIn(min = 96.dp), "🎲") { onJoin(game) } }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            CircularProgressIndicator()
            Text(stringResource(R.string.searching), style = MaterialTheme.typography.bodyLarge)
        }
        if (address == null) Text(stringResource(R.string.no_wifi), style = MaterialTheme.typography.titleMedium, color = Palette.berry)
        CardBox {
            Text(stringResource(R.string.enter_room), style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                room, { room = it.take(40); wrong = false }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(R.string.room_hint)) }, isError = wrong,
                supportingText = if (wrong) ({ Text(stringResource(R.string.bad_room)) }) else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { connect() }),
            )
            BigButton(stringResource(R.string.connect), enabled = room.isNotBlank()) { connect() }
        }
        CardBox {
            Text(stringResource(R.string.not_found), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.not_found_text))
            address?.let { Text(stringResource(R.string.own_address, it), color = Palette.soft) }
        }
        QuietButton(stringResource(R.string.back), icon = "⬅️", onClick = onBack)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(settings: Settings, speech: Boolean?, change: ((Settings) -> Settings) -> Unit, onTrySound: () -> Unit, onTrySpeech: () -> Unit, onBack: () -> Unit) = Page {
    Title(stringResource(R.string.settings))
    CardBox {
        Volume("🔊", stringResource(R.string.volume_sounds), settings.sounds, onTrySound) { v -> change { it.copy(sounds = v) } }
        Volume("👂", stringResource(R.string.volume_speech), settings.speech, onTrySpeech) { v -> change { it.copy(speech = v) } }
        if (speech == false) Text(stringResource(R.string.no_speech), color = Palette.soft)
        Volume("🎵", stringResource(R.string.volume_music), settings.music, {}) { v -> change { it.copy(music = v) } }
    }
    CardBox {
        Choice("📳", stringResource(R.string.vibration), settings.vibration) { v -> change { it.copy(vibration = v) } }
        Choice("🐌", stringResource(R.string.calm), settings.calm) { v -> change { it.copy(calm = v) } }
        Choice("👆", stringResource(R.string.touch_ball), settings.touchBall) { v -> change { it.copy(touchBall = v) } }
    }
    CardBox {
        Text(stringResource(R.string.trophies), style = MaterialTheme.typography.titleMedium)
        if (settings.awards.isEmpty()) Text(stringResource(R.string.no_trophies), color = Palette.soft)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) { settings.awards.forEach { Award(it) } }
    }
    QuietButton(stringResource(R.string.back), icon = "⬅️", onClick = onBack)
}

@Composable
fun Award(award: Achievement) = Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    Emoji("🏅", 28.dp)
    Text(
        stringResource(
            when (award) {
                Achievement.ANIMAL_EXPERTS -> R.string.award_animal_experts
                Achievement.BALL_MASTERS -> R.string.award_ball_masters
                Achievement.FAMILY_ORCHESTRA -> R.string.award_family_orchestra
                Achievement.PERFECT_TEAMWORK -> R.string.award_perfect_teamwork
                Achievement.EVERYONE_PARTICIPATED -> R.string.award_everyone_participated
            },
        ),
        style = MaterialTheme.typography.titleMedium,
    )
}

@Composable
private fun Volume(icon: String, label: String, value: Float, onDone: () -> Unit, onChange: (Float) -> Unit) = Column {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Emoji(icon, 24.dp)
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
    Slider(value, onChange, Modifier.semantics { contentDescription = label }, onValueChangeFinished = onDone)
}

@Composable
private fun Choice(icon: String, label: String, value: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(value, role = Role.Switch, onValueChange = onChange),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
) {
    Emoji(icon, 24.dp)
    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
    Switch(value, null)
}
