package app.kusabi.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary = Color(0xFFE4572E),
    onPrimary = Color(0xFF1C0A04),
    primaryContainer = Color(0xFF43261F),
    onPrimaryContainer = Color(0xFFFFDACE),
    secondary = Color(0xFFFFDACE),
    secondaryContainer = Color(0xFF43261F),
    onSecondaryContainer = Color(0xFFFFDACE),
    background = Color(0xFF141316),
    onBackground = Color(0xFFF8F2F0),
    surface = Color(0xFF1E1C21),
    onSurface = Color(0xFFF8F2F0),
    surfaceVariant = Color(0xFF302D33),
    onSurfaceVariant = Color(0xFFCBC1C3),
    surfaceContainerHighest = Color(0xFF302D33),
    surfaceContainerHigh = Color(0xFF28252B),
    surfaceContainer = Color(0xFF1E1C21),
    outline = Color(0xFF968A8E),
    outlineVariant = Color(0xFF403B42),
    error = Color(0xFFFF8E9D),
    onError = Color(0xFF390810),
    errorContainer = Color(0xFF492829),
    onErrorContainer = Color(0xFFFFDAD8),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFFA5371C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE2D8),
    onPrimaryContainer = Color(0xFF65210F),
    secondary = Color(0xFF65210F),
    secondaryContainer = Color(0xFFFFE2D8),
    onSecondaryContainer = Color(0xFF65210F),
    background = Color(0xFFFAF5F0),
    onBackground = Color(0xFF251F1E),
    surface = Color(0xFFFFFCF9),
    onSurface = Color(0xFF251F1E),
    surfaceVariant = Color(0xFFF0E8E2),
    onSurfaceVariant = Color(0xFF625653),
    surfaceContainerHighest = Color(0xFFF0E8E2),
    surfaceContainerHigh = Color(0xFFF5EDE7),
    surfaceContainer = Color(0xFFFFFCF9),
    outline = Color(0xFF82716B),
    outlineVariant = Color(0xFFE3D7D0),
    error = Color(0xFFB3213A),
    onError = Color.White,
    errorContainer = Color(0xFFFDE2DF),
    onErrorContainer = Color(0xFF651E21),
)

@Composable
fun KusabiTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content,
    )
}
