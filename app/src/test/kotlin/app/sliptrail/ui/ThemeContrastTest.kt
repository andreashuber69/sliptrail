package app.sliptrail.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeContrastTest {
    private fun contrast(a: Color, b: Color): Double {
        val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (light + 0.05) / (dark + 0.05)
    }

    private fun check(name: String, scheme: ColorScheme) {
        // Text and icons on the colours they sit on, at least 4.5:1 (WCAG AA).
        val texts = with(scheme) {
            mapOf(
                "onPrimary/primary" to (onPrimary to primary),
                "onPrimaryContainer/primaryContainer" to (onPrimaryContainer to primaryContainer),
                "onSecondary/secondary" to (onSecondary to secondary),
                "onSecondaryContainer/secondaryContainer (chips)" to (onSecondaryContainer to secondaryContainer),
                "onTertiary/tertiary" to (onTertiary to tertiary),
                "onTertiaryContainer/tertiaryContainer" to (onTertiaryContainer to tertiaryContainer),
                "onBackground/background" to (onBackground to background),
                "onSurface/surface" to (onSurface to surface),
                "onSurface/surfaceContainerHighest" to (onSurface to surfaceContainerHighest),
                "primary/surface" to (primary to surface),
                "primary/surfaceContainerHigh (dialog buttons)" to (primary to surfaceContainerHigh),
                "onSurfaceVariant/surface" to (onSurfaceVariant to surface),
                "onSurfaceVariant/surfaceVariant" to (onSurfaceVariant to surfaceVariant),
                "error/surface" to (error to surface),
                "onError/error" to (onError to error),
                "onErrorContainer/errorContainer" to (onErrorContainer to errorContainer),
                "inverseOnSurface/inverseSurface (snackbar)" to (inverseOnSurface to inverseSurface),
                "inversePrimary/inverseSurface (snackbar action)" to (inversePrimary to inverseSurface),
            )
        }
        for ((pair, colors) in texts) {
            val ratio = contrast(colors.first, colors.second)
            assertTrue("$name $pair is $ratio:1", ratio >= 4.5)
        }
        // The outline of a text field or an unselected chip must stand out from the page, at least 3:1.
        assertTrue("$name outline is ${contrast(scheme.outline, scheme.surface)}:1", contrast(scheme.outline, scheme.surface) >= 3.0)
    }

    @Test
    fun lightColorsAreReadable() = check("light", LightColors)

    @Test
    fun darkColorsAreReadable() = check("dark", DarkColors)

    @Test
    fun thePrimaryContainerIsWhiteOnTheIconGreenInBothThemes() {
        // The top bar, BrandButton, a selected BrandFilterChip, the floating button and a time picker's selected hour use it.
        for ((name, scheme) in mapOf("light" to LightColors, "dark" to DarkColors)) {
            assertEquals("$name primaryContainer", BrandGreen, scheme.primaryContainer)
            assertEquals("$name onPrimaryContainer", Color.White, scheme.onPrimaryContainer)
            assertTrue("white on the brand green is ${contrast(Color.White, BrandGreen)}:1", contrast(Color.White, BrandGreen) >= 4.5)
        }
    }
}
