package app.projectvault.android.ui

import app.projectvault.android.ui.theme.AvatarPalette
import app.projectvault.android.ui.theme.DarkColors
import app.projectvault.android.ui.theme.LightColors
import app.projectvault.android.ui.theme.contrastRatio
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** WCAG 2.2 AA: normal text needs at least 4.5:1 against its background. */
class ContrastTest {
    @Test fun formulaMatchesKnownValues() {
        assertEquals(21.0, contrastRatio(Color.Black, Color.White), 0.01)
        assertEquals(1.0, contrastRatio(Color.White, Color.White), 0.01)
        assertEquals(4.54, contrastRatio(Color(0xFF767676), Color.White), 0.01) // classic "just passes" grey
    }

    @Test fun themeTextPairsPassAA() {
        for ((name, scheme) in listOf("light" to LightColors, "dark" to DarkColors)) {
            val pairs = mapOf(
                "onSurface/surface" to (scheme.onSurface to scheme.surface),
                "onBackground/background" to (scheme.onBackground to scheme.background),
                "onPrimary/primary" to (scheme.onPrimary to scheme.primary),
                "primary/surface (text buttons)" to (scheme.primary to scheme.surface),
                "error/surface" to (scheme.error to scheme.surface),
                "onSurfaceVariant/surface" to (scheme.onSurfaceVariant to scheme.surface),
                "onSurface/surfaceContainerHighest (cards)" to (scheme.onSurface to scheme.surfaceContainerHighest),
            )
            for ((pair, colours) in pairs) {
                val ratio = contrastRatio(colours.first, colours.second)
                assertTrue("$name $pair = ${"%.2f".format(ratio)}", ratio >= 4.5)
            }
        }
    }

    @Test fun letterIconsAreReadable() {
        assertEquals(8, AvatarPalette.size)
        AvatarPalette.forEachIndexed { i, c ->
            val ratio = contrastRatio(Color.White, c)
            assertTrue("colour $i = ${"%.2f".format(ratio)}", ratio >= 4.5)
        }
    }
}
