package app.sliptrail.ui

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** The gestures of the photo viewer, on Android as Robolectric runs it on the JVM; [ZoomTest] has the arithmetic. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhotoViewerTest {
    private val folder = TemporaryFolder()

    /** The activity that the Compose rule starts, which the app's manifest does not name. */
    private val activity = object : ExternalResource() {
        override fun before() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            shadowOf(context.packageManager).addActivityIfNotPresent(ComponentName(context.packageName, ComponentActivity::class.java.name))
        }
    }
    private val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(folder).around(activity).around(compose)

    private lateinit var files: List<File>
    private var closed = false

    private fun photo(name: String) = folder.newFile(name).also { file ->
        file.outputStream().use { Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun show(pages: Int = 1) {
        files = List(pages) { photo("page$it.png") }
        compose.activityRule.scenario.onActivity(::setViewer)
        awaitPhoto()
    }

    /** As an activity of the app sets its content when Android creates it, the first time and after a rotation. */
    private fun setViewer(activity: ComponentActivity) = activity.setContent { PhotoViewer(files, 0, onClose = { closed = true }) }

    /** The photo is decoded on another thread. */
    private fun awaitPhoto() = compose.waitUntil(10_000) {
        compose.onAllNodes(hasContentDescription("Receipt photo")).fetchSemanticsNodes().isNotEmpty()
    }

    private fun image() = compose.onNodeWithContentDescription("Receipt photo")

    /** Where the photo's top left corner is: the more it is zoomed, the further up and left. */
    private fun corner() = image().fetchSemanticsNode().positionInRoot

    private fun pinchOut() = image().performTouchInput {
        pinch(center - Offset(20f, 20f), center - Offset(100f, 100f), center + Offset(20f, 20f), center + Offset(100f, 100f))
    }

    @Test
    fun aPinchZoomsAndThePhotoStaysWhereItIsWhenTheFingersLift() {
        show()
        val fit = corner()
        pinchOut()
        compose.waitForIdle()
        val zoomed = corner()
        assertTrue("$zoomed after $fit", zoomed.x < fit.x && zoomed.y < fit.y)
        image().assertIsDisplayed()
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(zoomed, corner())
    }

    @Test
    fun aDoubleTapZoomsInAndOutAgain() {
        show()
        val fit = corner()
        image().performTouchInput { doubleClick() }
        compose.waitForIdle()
        assertTrue(corner().x < fit.x)
        compose.mainClock.advanceTimeBy(1_000)
        image().performTouchInput { doubleClick() }
        compose.waitForIdle()
        assertEquals(fit, corner())
    }

    @Test
    fun aDragMovesAZoomedPhoto() {
        show()
        pinchOut()
        compose.waitForIdle()
        val zoomed = corner()
        image().performTouchInput { swipeLeft(startX = center.x + 50, endX = center.x - 50) }
        compose.waitForIdle()
        assertTrue(corner().x < zoomed.x)
    }

    @Test
    fun aSwipeAtFitTurnsThePage() {
        show(pages = 2)
        compose.onNodeWithText("Page 1 of 2").assertIsDisplayed()
        image().performTouchInput { swipeLeft() }
        compose.waitForIdle()
        compose.onNodeWithText("Page 2 of 2").assertIsDisplayed()
    }

    /** A rotation destroys the activity, and the viewer comes back from the saved state. */
    @Test
    fun afterARotationThePageIsTheSameAndItsPhotoWhole() {
        show(pages = 2)
        image().performTouchInput { swipeLeft() }
        compose.waitForIdle()
        val fit = corner()
        pinchOut()
        compose.waitForIdle()
        compose.activityRule.scenario.recreate()
        compose.activityRule.scenario.onActivity(::setViewer)
        awaitPhoto()
        compose.onNodeWithText("Page 2 of 2").assertIsDisplayed()
        assertEquals(fit, corner())
    }

    @Test
    fun closeCloses() {
        show()
        compose.onNodeWithText("Close").performClick()
        assertTrue(closed)
    }

    @Test
    fun backCloses() {
        show()
        compose.runOnUiThread { @Suppress("DEPRECATION") ShadowDialog.getLatestDialog().onBackPressed() }
        compose.waitForIdle()
        assertTrue(closed)
    }
}
