package family.chaos.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import family.chaos.R
import family.chaos.protocol.Avatars
import family.chaos.protocol.DeviceView

private val round = RoundedCornerShape(24.dp)

/** A scrolling column that stays readable on tablets and with very large text. */
@Composable
fun Page(modifier: Modifier = Modifier, centered: Boolean = false, content: @Composable ColumnScope.() -> Unit) =
    Box(modifier.fillMaxSize(), contentAlignment = if (centered) Alignment.Center else Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
    }

@Composable
fun BigButton(text: String, modifier: Modifier = Modifier, icon: String? = null, color: Color = Palette.sun, enabled: Boolean = true, onClick: () -> Unit) =
    Surface(
        onClick = onClick, enabled = enabled, shape = round, color = color,
        contentColor = if (color == Palette.leaf) Color.White else Palette.ink,
        modifier = modifier.fillMaxWidth().heightIn(min = 76.dp).alpha(if (enabled) 1f else 0.45f).semantics { role = Role.Button },
    ) {
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon?.let { Emoji(it, 32.dp) }
            Text(text, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        }
    }

@Composable
fun QuietButton(text: String, modifier: Modifier = Modifier, icon: String? = null, onClick: () -> Unit) =
    Surface(onClick = onClick, shape = round, color = Palette.card, modifier = modifier.fillMaxWidth().heightIn(min = 56.dp).semantics { role = Role.Button }) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon?.let { Emoji(it, 24.dp) }
            Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
    }

@Composable
fun RoundButton(icon: String, label: String, modifier: Modifier = Modifier, color: Color = Palette.card, enabled: Boolean = true, onClick: () -> Unit) =
    Surface(
        onClick = onClick, enabled = enabled, shape = CircleShape, color = color,
        modifier = modifier.size(54.dp).alpha(if (enabled) 1f else 0.4f).semantics { contentDescription = label; role = Role.Button },
    ) { Box(contentAlignment = Alignment.Center) { Emoji(icon, 24.dp) } }

@Composable
fun CardBox(modifier: Modifier = Modifier, border: Color? = null, content: @Composable ColumnScope.() -> Unit) =
    Surface(modifier.fillMaxWidth(), shape = round, color = Palette.card, border = border?.let { BorderStroke(3.dp, it) }) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }

/** A picture sign. Sized in dp, because the picture itself should not grow with the text size. Not read out. */
@Composable
fun Emoji(text: String, size: Dp, modifier: Modifier = Modifier) {
    val fontSize = with(LocalDensity.current) { size.toSp() }
    Text(text, fontSize = fontSize, lineHeight = fontSize * 1.2f, textAlign = TextAlign.Center, modifier = modifier.clearAndSetSemantics { })
}

@Composable
fun Title(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center, modifier = modifier.semantics { heading() })

@Composable
fun Body(text: String, modifier: Modifier = Modifier, soft: Boolean = false) =
    Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = if (soft) Palette.soft else Palette.ink, modifier = modifier)

@Composable
fun StarRow(count: Int, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.stars, count)
    Row(modifier.semantics(mergeDescendants = true) { contentDescription = label }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(3) { Emoji("⭐", 44.dp, Modifier.alpha(if (it < count) 1f else 0.18f)) }
    }
}

@Composable
fun Stepper(value: String, onLess: () -> Unit, onMore: () -> Unit) = Row(
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
) {
    RoundButton("➖", stringResource(R.string.fewer), color = Palette.ground, onClick = onLess)
    Text(value, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.widthIn(min = 32.dp))
    RoundButton("➕", stringResource(R.string.more), color = Palette.ground, onClick = onMore)
}

@Composable
fun avatarName(avatar: String): String = LocalResources.current.getStringArray(R.array.avatar_names).getOrNull(Avatars.all.indexOf(avatar)).orEmpty()

@Composable
fun DeviceView.title(): String = name.ifBlank { avatarName(avatar) }
