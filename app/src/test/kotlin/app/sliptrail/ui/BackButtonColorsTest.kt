package app.sliptrail.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Runs the real Compose runtime and Material 3, without a screen, to see which colours the back buttons get. Material keeps the default
 * icon button colours in the ColorScheme, which here lives as long as the process, and fills them in with the content colour of the first
 * icon button that asks, wherever it is: the arrow of the camera, outside any bar, left the arrows of all the green bars black for good.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BackButtonColorsTest {
    private object NoApplier : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = Unit
        override fun insertBottomUp(index: Int, instance: Unit) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun onClear() = Unit
    }

    /** The colours of a back button on the camera, where nothing sets a content colour (black), and of one in a top bar, which sets the bar's. */
    private class Arrows(val camera: IconButtonColors, val bar: IconButtonColors)

    @Composable
    private fun arrows(scheme: ColorScheme, cameraFirst: Boolean, onResult: (Arrows) -> Unit) {
        MaterialTheme(colorScheme = scheme) {
            val camera: IconButtonColors
            val bar: IconButtonColors
            if (cameraFirst) {
                camera = onCamera()
                bar = inTopBar(scheme)
            } else {
                bar = inTopBar(scheme)
                camera = onCamera()
            }
            onResult(Arrows(camera, bar))
        }
    }

    @Composable
    private fun onCamera() = backButtonColors(Color.White)

    @Composable
    private fun inTopBar(scheme: ColorScheme): IconButtonColors {
        var colors: IconButtonColors? = null
        CompositionLocalProvider(LocalContentColor provides scheme.onPrimaryContainer) { colors = backButtonColors(Color.Unspecified) }
        return colors!!
    }

    /** A fresh scheme, as the app has one per process: the colours Material keeps in it start empty. */
    private fun arrows(scheme: ColorScheme, cameraFirst: Boolean): Arrows = run {
        var result: Arrows? = null
        runTest {
            val recomposer = Recomposer(coroutineContext)
            val composition = Composition(NoApplier, recomposer)
            composition.setContent { arrows(scheme.copy(), cameraFirst) { result = it } }
            Snapshot.sendApplyNotifications()
            composition.dispose()
            recomposer.cancel()
        }
        result!!
    }

    @Test
    fun theArrowInABarIsWhiteInDarkModeWhateverArrowCameFirst() {
        for (cameraFirst in listOf(true, false)) {
            val arrows = arrows(DarkColors, cameraFirst)
            assertEquals("camera first: $cameraFirst", DarkColors.onPrimaryContainer, arrows.bar.contentColor)
            assertEquals("camera first: $cameraFirst", Color.White, arrows.camera.contentColor)
        }
    }

    @Test
    fun theArrowInABarIsWhiteInLightModeWhateverArrowCameFirst() {
        for (cameraFirst in listOf(true, false)) {
            val arrows = arrows(LightColors, cameraFirst)
            assertEquals("camera first: $cameraFirst", LightColors.onPrimaryContainer, arrows.bar.contentColor)
            assertEquals("camera first: $cameraFirst", Color.White, arrows.camera.contentColor)
        }
    }

    @Test
    fun aDisabledArrowIsTheDimmedColourOfItsOwnBar() {
        for (cameraFirst in listOf(true, false)) {
            val arrows = arrows(DarkColors, cameraFirst)
            assertEquals("camera first: $cameraFirst", DarkColors.onPrimaryContainer.copy(alpha = 0.38f), arrows.bar.disabledContentColor)
        }
    }
}
