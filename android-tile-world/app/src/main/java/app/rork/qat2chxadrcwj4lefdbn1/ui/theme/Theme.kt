package app.rork.qat2chxadrcwj4lefdbn1.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Earth-Scale Tile World palette, from the prototype's CSS:
// bg #0d1520, buttons #22344a, text #e8edf2.
private val Scheme = darkColorScheme(
    primary = Color(0xFF22344A),
    onPrimary = Color(0xFFE8EDF2),
    secondary = Color(0xFF22344A),
    onSecondary = Color(0xFFE8EDF2),
    background = Color(0xFF0D1520),
    onBackground = Color(0xFFE8EDF2),
    surface = Color(0xFF0D1520),
    onSurface = Color(0xFFE8EDF2),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = Scheme,
        content = content,
    )
}
