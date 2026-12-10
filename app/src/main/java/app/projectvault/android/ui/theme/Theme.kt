package app.projectvault.android.ui.theme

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

internal val LightColors = lightColorScheme(
    primary = Steel,
    onPrimary = Color.White,
    secondary = Teal,
    background = Color(0xFFF7F9FC),
    surface = Color.White,
    onSurface = Navy,
)

internal val DarkColors = darkColorScheme(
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

/** Letter-icon backgrounds (white text on top). Index = Account.colour. Each passes WCAG AA with white. */
val AvatarPalette: List<Color> = listOf(
    Color(0xFF1E5AA8), // blue
    Color(0xFF2E7D32), // green
    Color(0xFFB3261E), // red
    Color(0xFF6A1B9A), // purple
    Color(0xFF8D4E00), // amber-brown
    Color(0xFF00695C), // teal
    Color(0xFFAD1457), // pink
    Color(0xFF37474F), // slate
)

/** WCAG 2.x contrast ratio between two opaque colours (1.0 = none, 21.0 = black on white). */
fun contrastRatio(a: Color, b: Color): Double {
    fun channel(c: Float): Double = if (c <= 0.04045f) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
    fun luminance(c: Color) = 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
    val (hi, lo) = listOf(luminance(a), luminance(b)).sortedDescending()
    return (hi + 0.05) / (lo + 0.05)
}
