package io.github.zulubax.projectvault.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Navy = Color(0xFF0F1B2D)
private val Steel = Color(0xFF3D5A80)
private val Ice = Color(0xFFE8EEF6)
private val Teal = Color(0xFF2A9D8F)

private val LightColors = lightColorScheme(
    primary = Steel,
    onPrimary = Color.White,
    secondary = Teal,
    background = Color(0xFFF7F9FC),
    surface = Color.White,
    onSurface = Navy,
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF98C1D9),
    onPrimary = Navy,
    secondary = Color(0xFF6FD3C6),
    background = Navy,
    surface = Color(0xFF16263D),
    onSurface = Ice,
)

/**
 * Follows the system light/dark setting by default (spec §9). The user-selectable override
 * arrives with the Settings screen in Phase 5. Dynamic (wallpaper) colour is off on purpose so
 * security indicators always look the same.
 */
@Composable
fun ProjectVaultTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}
