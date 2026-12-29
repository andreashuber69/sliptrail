package app.sliptrail.ui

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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The time picker's buttons at the largest font, in German, whose words are longer than the English ones. */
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
}
