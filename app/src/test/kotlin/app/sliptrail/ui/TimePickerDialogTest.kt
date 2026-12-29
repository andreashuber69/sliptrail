package app.sliptrail.ui

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The time picker in German, whose words are longer than the English ones, at the largest font. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w360dp-h780dp", fontScale = 2f)
class TimePickerDialogTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(ComposeActivity()).around(compose)

    private fun lines(text: String): Int {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single().lineCount
    }

    @Test
    fun everyButtonIsWholeAndOkPicksTheTime() {
        var picked: LocalTime? = null
        compose.activityRule.scenario.onActivity { it.setContent { TimePickerDialogFor(LocalTime.of(19, 58), { time -> picked = time }, {}) } }
        for (label in listOf("Keine Uhrzeit", "Abbrechen", "OK")) {
            compose.onNodeWithText(label).assertIsDisplayed()
            assertEquals(label, 1, lines(label))
        }
        compose.onNodeWithText("OK").performClick()
        assertEquals(LocalTime.of(19, 58), picked)
    }

    /** Swiss German, which takes the text from German, with the phone set to a 12-hour clock. */
    @Test
    @Config(qualifiers = "de-rCH-w360dp-h780dp")
    fun theAfternoonReadsPm() {
        Settings.System.putString(RuntimeEnvironment.getApplication().contentResolver, Settings.System.TIME_12_24, "12")
        compose.activityRule.scenario.onActivity { it.setContent { TimePickerDialogFor(LocalTime.of(19, 58), {}, {}) } }
        compose.onNodeWithText("PM").assertIsDisplayed()
    }
}
