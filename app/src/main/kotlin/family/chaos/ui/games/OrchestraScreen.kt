package family.chaos.ui.games

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import family.chaos.R
import family.chaos.audio.Sound
import family.chaos.games.orchestra.Instrument
import family.chaos.games.orchestra.OrchestraAction
import family.chaos.games.orchestra.OrchestraView
import family.chaos.games.orchestra.Part
import family.chaos.ui.Emoji
import family.chaos.ui.Page
import family.chaos.ui.Palette
import family.chaos.ui.QuietButton
import family.chaos.ui.Title

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GameScope.OrchestraScreen(v: OrchestraView) {
    // In the demonstration every phone plays its own instruments.
    LaunchedEffect(v.level, v.position, v.sounding) {
        v.sounding?.takeIf { it in v.mine }?.let { play(it.sound, 1f) }
    }
    Page {
        Title(
            stringResource(
                when {
                    v.freestyle -> R.string.freestyle_go
                    v.part == Part.DEMO -> R.string.listen
                    v.part != Part.PLAY -> R.string.bravo
                    v.next != null && v.next in v.mine -> R.string.your_turn
                    v.next != null -> R.string.others_turn
                    else -> R.string.play_now
                },
            ),
        )
        if (!v.freestyle) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                v.notes.forEachIndexed { i, note -> Note(note ?: v.next.takeIf { i == v.position }, i == v.position) }
            }
        }
        v.mine.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                row.forEach { instrument ->
                    Key(instrument, instrument == v.next || instrument == v.sounding, Modifier.weight(1f)) {
                        if (!frozen) {
                            // Heard at once; the host only hears about it afterwards.
                            play(instrument.sound, 1f)
                            if (!v.freestyle) send(OrchestraAction.serializer(), OrchestraAction.Play(instrument))
                        }
                    }
                }
            }
        }
        if (v.freestyle) {
            QuietButton(stringResource(R.string.finish), icon = "✅") { send(OrchestraAction.serializer(), OrchestraAction.Finish) }
        } else if (v.part == Part.PLAY) {
            QuietButton(stringResource(R.string.listen_again), icon = "👂") { send(OrchestraAction.serializer(), OrchestraAction.ListenAgain) }
        }
    }
}

@Composable
private fun Note(instrument: Instrument?, now: Boolean) = Surface(
    shape = RoundedCornerShape(14.dp), color = if (now) Palette.sun else Palette.card,
    border = if (now) BorderStroke(4.dp, Palette.ink) else null, modifier = Modifier.size(52.dp),
) { Box(contentAlignment = Alignment.Center) { if (instrument != null) Picture(instrument, 30.dp) else Emoji("·", 24.dp) } }

@Composable
private fun Key(instrument: Instrument, marked: Boolean, modifier: Modifier, onPlay: () -> Unit) {
    val current by rememberUpdatedState(onPlay)
    Surface(
        shape = RoundedCornerShape(24.dp), color = if (marked) Palette.sun else Palette.card,
        border = BorderStroke(if (marked) 8.dp else 3.dp, if (marked) Palette.ink else Palette.line),
        modifier = modifier.heightIn(min = 170.dp)
            // Sounds on touch, not on release, like a real instrument.
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume(); current() } }
            .semantics(mergeDescendants = true) { role = Role.Button; onClick { current(); true } },
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center, modifier = Modifier.padding(12.dp)) {
            Picture(instrument, 84.dp)
            Text((if (marked) "👆 " else "") + stringResource(instrument.label), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun Picture(instrument: Instrument, size: Dp) = when (instrument) {
    Instrument.DRUM -> Emoji("🥁", size)
    Instrument.PIANO -> Emoji("🎹", size)
    Instrument.BELL -> Emoji("🔔", size)
    // No emoji for these on every phone, so they are drawn.
    Instrument.TAMBOURINE -> Image(painterResource(R.drawable.instrument_tambourine), null, Modifier.size(size))
    Instrument.XYLOPHONE -> Image(painterResource(R.drawable.instrument_xylophone), null, Modifier.size(size))
    Instrument.TRIANGLE -> Image(painterResource(R.drawable.instrument_triangle), null, Modifier.size(size))
}

private val Instrument.sound: Sound
    get() = when (this) {
        Instrument.DRUM -> Sound.DRUM
        Instrument.PIANO -> Sound.PIANO
        Instrument.BELL -> Sound.BELL
        Instrument.TAMBOURINE -> Sound.TAMBOURINE
        Instrument.XYLOPHONE -> Sound.XYLOPHONE
        Instrument.TRIANGLE -> Sound.TRIANGLE
    }

private val Instrument.label: Int
    get() = when (this) {
        Instrument.DRUM -> R.string.instrument_drum
        Instrument.PIANO -> R.string.instrument_piano
        Instrument.BELL -> R.string.instrument_bell
        Instrument.TAMBOURINE -> R.string.instrument_tambourine
        Instrument.XYLOPHONE -> R.string.instrument_xylophone
        Instrument.TRIANGLE -> R.string.instrument_triangle
    }
