package app.sliptrail.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Menus, buttons and the top bar in German, whose words are longer than the English ones, at the largest font. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w448dp-h997dp", fontScale = 2f)
class LargeFontTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(ComposeActivity()).around(compose)

    private fun show(content: @Composable () -> Unit) {
        compose.activityRule.scenario.onActivity { it.setContent { LedgerTheme(content) } }
        compose.waitForIdle()
    }

    /** The lines of [text] as they are laid out, which joined give the text again only if no word is broken or cut off. */
    private fun lines(text: String): List<String> {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        return (0 until layout.lineCount).map { if (layout.isLineEllipsized(it)) "…" else text.substring(layout.getLineStart(it), layout.getLineEnd(it)).trim() }
    }

    private fun top(text: String) = compose.onNodeWithText(text).getBoundsInRoot().top

    @Test
    fun aMenuIsAsWideAsItsEntry() {
        show { DropdownMenu(expanded = true, onDismissRequest = {}) { MenuItem("Als nicht erstattet markieren", onClick = {}) } }
        assertEquals(listOf("Als nicht erstattet markieren"), lines("Als nicht erstattet markieren"))
    }

    @Test
    fun buttonsWithNoRoomSideBySideStack() {
        show { ButtonPair({ OutlinedButton(onClick = {}, it) { Text("Foto hinzufügen") } }, { Button(onClick = {}, it) { Text("Fertig") } }) }
        assertEquals(listOf("Foto hinzufügen"), lines("Foto hinzufügen"))
        assert(top("Fertig") > top("Foto hinzufügen"))
    }

    @Test
    fun shortButtonsStaySideBySide() {
        show { ButtonPair({ OutlinedButton(onClick = {}, it) { Text("Ja") } }, { Button(onClick = {}, it) { Text("Nein") } }) }
        assertEquals(top("Ja"), top("Nein"))
    }

    @Test
    @Config(qualifiers = "de-w360dp-h780dp")
    fun aTitleWithNoRoomOnOneLineBreaksBetweenWords() {
        show {
            LedgerTopAppBar(title = "Auslage 4 von 5", navigationIcon = { BackButton(onClick = {}) }, actions = {
                BarTextButton(onClick = {}) { Text("Speichern") }
                OverflowButton("Weitere Optionen") {}
            })
        }
        assertEquals("Auslage 4 von 5", lines("Auslage 4 von 5").joinToString(" "))
    }
}
