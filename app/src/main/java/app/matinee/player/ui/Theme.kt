package app.matinee.player.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import app.matinee.player.data.Settings
import app.matinee.player.data.ThemeMode

val Vermilion = Color(0xFFFF6A45)

private val Dark = darkColorScheme(
    primary = Vermilion,
    onPrimary = Color(0xFF2B0A02),
    primaryContainer = Color(0xFF45221A),
    onPrimaryContainer = Color(0xFFFFD9CF),
    secondary = Color(0xFFFFB5A0),
    secondaryContainer = Color(0xFF45221A),
    onSecondaryContainer = Color(0xFFFFD9CF),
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
    primary = Color(0xFFC83A16),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDFD6),
    onPrimaryContainer = Color(0xFF5A1705),
    secondary = Color(0xFFA8351A),
    secondaryContainer = Color(0xFFFFDFD6),
    onSecondaryContainer = Color(0xFF5A1705),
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

@Composable
fun isDarkTheme(): Boolean = when (Settings.theme) {
    ThemeMode.System -> isSystemInDarkTheme()
    ThemeMode.Dark -> true
    ThemeMode.Light -> false
}

@Composable
fun MatineeTheme(dark: Boolean = isDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, typography = Type, content = content)
}
