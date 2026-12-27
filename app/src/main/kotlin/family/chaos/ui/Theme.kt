package family.chaos.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** The same colours as web/style.css. */
object Palette {
    val ground = Color(0xFFE9F2F5)
    val card = Color.White
    val ink = Color(0xFF1B2A41)
    val soft = Color(0xFF51617A)
    val sun = Color(0xFFFFC93C)
    val leaf = Color(0xFF1E7F5C)
    val deepLeaf = Color(0xFF123F30)
    val berry = Color(0xFFB8324F)
    val line = Color(0xFFC9D7DE)
}

@Composable
fun FamilyTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = lightColorScheme(
        primary = Palette.ink, onPrimary = Color.White,
        secondary = Palette.leaf, onSecondary = Color.White,
        secondaryContainer = Palette.sun, onSecondaryContainer = Palette.ink,
        background = Palette.ground, onBackground = Palette.ink,
        surface = Palette.card, onSurface = Palette.ink, onSurfaceVariant = Palette.soft,
        surfaceContainerHigh = Palette.card, surfaceContainerHighest = Palette.line,
        outline = Palette.soft, error = Palette.berry,
    ),
    typography = Typography(
        headlineMedium = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold),
        titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
        titleMedium = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
        bodyLarge = TextStyle(fontSize = 18.sp, lineHeight = 26.sp),
        labelLarge = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    ),
    content = content,
)
