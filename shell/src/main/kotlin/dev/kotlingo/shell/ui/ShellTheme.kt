package dev.kotlingo.shell.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kotlingo.shell.KotlinGoApplication
import dev.kotlingo.shell.ThemeMode

/** Kotlin Go's brand colors; the app's accent is Kotlin's purple, in the color schemes below. */
object Brand {
    /** The tile the Launch rockets sit on, as on the launcher icon, in light and in dark mode. */
    val Tile = Color(0xFFF7F6FB)
    val TileDark = Color(0xFF0C0E14)
}

private val Light = lightColorScheme(
    primary = Color(0xFF6A3FF5),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEEE9FE),
    onPrimaryContainer = Color(0xFF2B1470),
    secondary = Color(0xFF5E5D66),
    secondaryContainer = Color(0xFFEDEDF0),
    onSecondaryContainer = Color(0xFF1C1B20),
    background = Color(0xFFF7F7F8),
    surface = Color(0xFFF7F7F8),
    onSurface = Color(0xFF17171A),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF2F2F4),
    surfaceContainer = Color(0xFFEDEDF0),
    surfaceContainerHigh = Color(0xFFE7E7EA),
    surfaceContainerHighest = Color(0xFFE1E1E5),
    onSurfaceVariant = Color(0xFF61606A),
    outline = Color(0xFFC9C8CF),
    outlineVariant = Color(0xFFE2E1E6),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFA98BFF),
    onPrimary = Color(0xFF1F0B5C),
    primaryContainer = Color(0xFF2E2547),
    onPrimaryContainer = Color(0xFFE6DEFF),
    secondary = Color(0xFFC6C5CE),
    secondaryContainer = Color(0xFF2A2A2F),
    onSecondaryContainer = Color(0xFFE4E3EA),
    background = Color(0xFF0F0F11),
    surface = Color(0xFF0F0F11),
    onSurface = Color(0xFFEDEDF0),
    surfaceContainerLowest = Color(0xFF17171A),
    surfaceContainerLow = Color(0xFF151518),
    surfaceContainer = Color(0xFF1C1C20),
    surfaceContainerHigh = Color(0xFF242428),
    surfaceContainerHighest = Color(0xFF2D2D32),
    onSurfaceVariant = Color(0xFFA3A2AC),
    outline = Color(0xFF45444B),
    outlineVariant = Color(0xFF2A2A2F),
)

/** The shell's own look, following the theme chosen in Profile. Never wraps the loaded app, which brings its own. */
@Composable
fun ShellTheme(content: @Composable () -> Unit) {
    // The activity's application: inside a loaded app the application context is the app's own.
    val app = requireNotNull(LocalActivity.current).application as KotlinGoApplication
    val settings by app.settings.settings.collectAsStateWithLifecycle()
    val dark = when (settings.theme) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
}
