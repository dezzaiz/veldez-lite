package id.veldez.lite.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val WarmPaperLight = lightColorScheme(
    primary = Color(0xFF18181B),
    onPrimary = Color(0xFFFAFAFA),
    secondary = Color(0xFF3F3F46),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFF6F4EE),
    onBackground = Color(0xFF18181B),
    surface = Color(0xFFECE9E0),
    onSurface = Color(0xFF18181B),
    surfaceVariant = Color(0xFFE5E1D6),
    onSurfaceVariant = Color(0xFF52525B),
    outline = Color(0xFFD4CFC2)
)

private val MonochromeDark = darkColorScheme(
    primary = Color(0xFFF4F4F5),
    onPrimary = Color(0xFF111113),
    secondary = Color(0xFFA1A1AA),
    onSecondary = Color(0xFF111113),
    background = Color(0xFF111113),
    onBackground = Color(0xFFF4F4F5),
    surface = Color(0xFF1B1B1F),
    onSurface = Color(0xFFF4F4F5),
    surfaceVariant = Color(0xFF242429),
    onSurfaceVariant = Color(0xFFA1A1AA),
    outline = Color(0xFF32323A)
)

@Composable
fun VeldezLiteTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) MonochromeDark else WarmPaperLight,
        content = content
    )
}
