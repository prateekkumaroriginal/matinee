package app.replayer.player.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import app.replayer.player.data.Accent
import app.replayer.player.data.Settings
import app.replayer.player.data.ThemeMode

private val Dark = darkColorScheme(
    background = Color(0xFF0F1114),
    onBackground = Color(0xFFECEEF1),
    surface = Color(0xFF0F1114),
    onSurface = Color(0xFFECEEF1),
    onSurfaceVariant = Color(0xFF9CA3AE),
    surfaceVariant = Color(0xFF23272E),
    surfaceContainerLowest = Color(0xFF0A0C0E),
    surfaceContainerLow = Color(0xFF15181C),
    surfaceContainer = Color(0xFF191C21),
    surfaceContainerHigh = Color(0xFF20242A),
    surfaceContainerHighest = Color(0xFF292E35),
    outline = Color(0xFF59606B),
    outlineVariant = Color(0xFF2A2F37),
)

private val Light = lightColorScheme(
    background = Color(0xFFF7F8F9),
    onBackground = Color(0xFF16191D),
    surface = Color(0xFFF7F8F9),
    onSurface = Color(0xFF16191D),
    onSurfaceVariant = Color(0xFF5B636E),
    surfaceVariant = Color(0xFFE4E7EA),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF1F3F4),
    surfaceContainer = Color(0xFFECEEF0),
    surfaceContainerHigh = Color(0xFFE5E8EB),
    surfaceContainerHighest = Color(0xFFDDE1E5),
    outline = Color(0xFF89919C),
    outlineVariant = Color(0xFFD5DADF),
)

private val Type = Typography().run {
    copy(
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
    )
}

/** Tints a neutral scheme with an accent. Everything coloured in the app comes from these few roles. */
fun colorsFor(accent: Accent, dark: Boolean): ColorScheme {
    val base = if (dark) Dark else Light
    val primary = Color(if (dark) accent.onDark else accent.onLight)
    val container = lerp(base.surface, primary, if (dark) 0.24f else 0.18f)
    val onContainer = lerp(primary, if (dark) Color.White else Color.Black, if (dark) 0.7f else 0.5f)
    return base.copy(
        primary = primary,
        onPrimary = if (dark) lerp(primary, Color.Black, 0.86f) else Color.White,
        primaryContainer = container,
        onPrimaryContainer = onContainer,
        secondary = lerp(primary, if (dark) Color.White else Color.Black, if (dark) 0.4f else 0.15f),
        secondaryContainer = container,
        onSecondaryContainer = onContainer,
    )
}

@Composable
fun isDarkTheme(): Boolean = when (Settings.theme) {
    ThemeMode.System -> isSystemInDarkTheme()
    ThemeMode.Dark -> true
    ThemeMode.Light -> false
}

@Composable
fun ReplayerTheme(dark: Boolean = isDarkTheme(), content: @Composable () -> Unit) {
    val colors = remember(Settings.accent, dark) { colorsFor(Settings.accent, dark) }
    MaterialTheme(colorScheme = colors, typography = Type, content = content)
}
