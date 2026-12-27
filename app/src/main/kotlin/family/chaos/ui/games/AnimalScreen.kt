package family.chaos.ui.games

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import family.chaos.R
import family.chaos.games.animal.AnimalAction
import family.chaos.games.animal.AnimalView
import family.chaos.games.animal.Prompt
import family.chaos.ui.BigButton
import family.chaos.ui.Body
import family.chaos.ui.Emoji
import family.chaos.ui.Page
import family.chaos.ui.Palette
import family.chaos.ui.QuietButton
import family.chaos.ui.StarRow
import family.chaos.ui.Title

@Composable
fun GameScope.AnimalScreen(v: AnimalView) {
    fun send(action: AnimalAction) = send(AnimalAction.serializer(), action)
    val prompt = v.prompt
    when {
        v.performing && !v.revealed && prompt != null -> {
            val words = stringResource(R.string.make_sound) + " " + stringResource(prompt.label)
            LaunchedEffect(v.turn, prompt) { say(words) }
            Page(centered = true) {
                Title(stringResource(R.string.make_sound))
                Emoji(prompt.picture, 170.dp)
                Text(stringResource(prompt.label), style = MaterialTheme.typography.titleLarge)
                Body(stringResource(R.string.guessed, v.solvedCount, v.guessers), soft = true)
                if (v.solvedCount == 0) QuietButton(stringResource(R.string.other_picture)) { send(AnimalAction.OtherPrompt(v.turn)) }
                QuietButton(stringResource(R.string.show_answer)) { send(AnimalAction.Next(v.turn, false)) }
            }
        }
        v.revealed && prompt != null -> Page(centered = true) {
            Title(stringResource(R.string.it_was))
            Emoji(prompt.picture, 170.dp)
            Text(stringResource(prompt.label), style = MaterialTheme.typography.titleLarge)
            v.stars?.let { StarRow(it) }
            if (v.performing) {
                BigButton(stringResource(R.string.next)) { send(AnimalAction.Next(v.turn, true)) }
            } else {
                Body(stringResource(R.string.wait_host), soft = true)
            }
        }
        else -> Guessing(v, ::send)
    }
}

@Composable
private fun GameScope.Guessing(v: AnimalView, send: (AnimalAction) -> Unit) {
    var last by rememberSaveable(v.turn) { mutableStateOf<Prompt?>(null) }
    Page {
        Title(stringResource(if (v.solved) R.string.solved_wait else R.string.what_is_it))
        Body(stringResource(R.string.listen_to, label(v.performer)), soft = true)
        v.options.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                pair.forEach { option ->
                    val wrong = option in v.wrong
                    val right = v.solved && option == last && !wrong
                    val name = stringResource(option.label)
                    Surface(
                        onClick = { last = option; send(AnimalAction.Guess(v.turn, option)) },
                        enabled = !wrong && !v.solved,
                        shape = RoundedCornerShape(24.dp), color = Palette.card,
                        border = BorderStroke(if (right) 7.dp else 3.dp, if (right) Palette.leaf else Palette.line),
                        modifier = Modifier.weight(1f).heightIn(min = 160.dp).alpha(if (wrong) 0.45f else 1f).semantics { contentDescription = name },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Emoji(option.picture, 84.dp)
                            if (wrong || right) {
                                Box(Modifier.matchParentSize().padding(12.dp), contentAlignment = Alignment.TopEnd) { Emoji(if (right) "✅" else "❌", 28.dp) }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val Prompt.label: Int
    get() = when (this) {
        Prompt.COW -> R.string.prompt_cow
        Prompt.PIG -> R.string.prompt_pig
        Prompt.HORSE -> R.string.prompt_horse
        Prompt.SHEEP -> R.string.prompt_sheep
        Prompt.ROOSTER -> R.string.prompt_rooster
        Prompt.DUCK -> R.string.prompt_duck
        Prompt.LION -> R.string.prompt_lion
        Prompt.MONKEY -> R.string.prompt_monkey
        Prompt.ELEPHANT -> R.string.prompt_elephant
        Prompt.WOLF -> R.string.prompt_wolf
        Prompt.OWL -> R.string.prompt_owl
        Prompt.DOG -> R.string.prompt_dog
        Prompt.CAT -> R.string.prompt_cat
        Prompt.FROG -> R.string.prompt_frog
        Prompt.BEE -> R.string.prompt_bee
        Prompt.SNAKE -> R.string.prompt_snake
        Prompt.MOUSE -> R.string.prompt_mouse
        Prompt.TRAIN -> R.string.prompt_train
        Prompt.AMBULANCE -> R.string.prompt_ambulance
        Prompt.MOTORBIKE -> R.string.prompt_motorbike
        Prompt.HELICOPTER -> R.string.prompt_helicopter
        Prompt.TRACTOR -> R.string.prompt_tractor
        Prompt.CAR -> R.string.prompt_car
        Prompt.ALARM_CLOCK -> R.string.prompt_alarm_clock
        Prompt.PHONE -> R.string.prompt_phone
        Prompt.BELL -> R.string.prompt_bell
        Prompt.DRUM -> R.string.prompt_drum
        Prompt.TRUMPET -> R.string.prompt_trumpet
        Prompt.BABY -> R.string.prompt_baby
    }
