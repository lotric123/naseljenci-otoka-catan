package si.otoknaseljencev.tablet.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val TabletColorScheme = darkColorScheme(
    primary = Color(0xFFE6B84C),
    onPrimary = Color(0xFF1F1600),
    secondary = Color(0xFF4FB3BF),
    onSecondary = Color(0xFF002429),
    background = Color(0xFF0B2538),
    onBackground = Color(0xFFF3EFE6),
    surface = Color(0xFF113147),
    onSurface = Color(0xFFF3EFE6),
    surfaceVariant = Color(0xFF19415C),
    onSurfaceVariant = Color(0xFFC8D6E0),
    error = Color(0xFFEF5350)
)

@Composable
fun TabletTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TabletColorScheme,
        content = content
    )
}
