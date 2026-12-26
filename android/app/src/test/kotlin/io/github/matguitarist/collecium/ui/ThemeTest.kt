package io.github.matguitarist.collecium.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.matguitarist.collecium.settings.Accent
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTest {
    private fun contrast(one: Color, other: Color): Float {
        val (dark, light) = listOf(one.luminance(), other.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }

    /** Text needs 4.5 to 1, on everything it's written on. */
    @Test
    fun everyAccentCanBeRead() {
        for (accent in Accent.entries - Accent.Wallpaper) for (isDark in listOf(false, true)) with(colors(accent, isDark)) {
            val pairs = mapOf(
                "on the page" to (primary to background), "on a card" to (primary to surfaceContainer), "on a sheet" to (primary to surfaceContainerLow),
                "on a button" to (onPrimary to primary), "on what's chosen" to (onPrimaryContainer to primaryContainer),
                "icon on what's chosen" to (primary to primaryContainer), "Undo" to (inversePrimary to inverseSurface),
                "detail" to (onSurfaceVariant to surfaceContainer), "error" to (error to surfaceContainer),
            )
            for ((where, pair) in pairs) {
                // An icon needs 3 to 1.
                val least = if (where.startsWith("icon")) 3f else 4.5f
                val found = contrast(pair.first, pair.second)
                assertTrue("$accent, dark $isDark, $where: $found", found >= least)
            }
        }
        assertTrue(contrast(OnSticker, Sticker) >= 4.5f)
    }
}
