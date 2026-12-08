package id.lyytzy.lcam.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LcamColors = darkColorScheme(
    primary = Color(0xFFB9F4E5),
    secondary = Color(0xFFA8C9FF),
    background = Color(0xFF090D13),
    surface = Color(0xFF151D27),
    onPrimary = Color(0xFF071410),
    onBackground = Color(0xFFF2F5F8),
    onSurface = Color(0xFFF2F5F8)
)

@Composable
fun LcamTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = LcamColors, content = content)
}
