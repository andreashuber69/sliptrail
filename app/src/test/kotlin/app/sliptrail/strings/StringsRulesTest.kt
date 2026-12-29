package app.sliptrail.strings

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The rules of [StringsTest] on small files, so that they are known to catch what they are for. */
class StringsRulesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun strings(body: String): Map<String, Entry> =
        parseStrings(folder.newFile().also { it.writeText("<resources>$body</resources>") })

    private val english by lazy {
        strings(
            """
            <string name="a">Hello</string>
            <string name="b">%1${'$'}s has %2${'$'}d</string>
            <plurals name="c"><item quantity="one">One expense</item><item quantity="other">%d expenses</item></plurals>
            <string name="d" translatable="false">SlipTrail</string>
            """,
        )
    }

    @Test
    fun aCompleteTranslationHasNoProblems() {
        val german = strings(
            """
            <string name="a">Hallo</string>
            <string name="b">%2${'$'}d hat %1${'$'}s</string>
            <plurals name="c"><item quantity="one">Eine Ausgabe</item><item quantity="other">%d Ausgaben</item></plurals>
            """,
        )
        assertEquals(emptyList<String>(), problems("de", english, german))
    }

    @Test
    fun saysWhatIsMissingOrExtraOrOfAnotherKind() {
        val german = strings(
            """
            <string name="b">%1${'$'}s hat</string>
            <string name="c">Ausgaben</string>
            <string name="e">Zuviel</string>
            """,
        )
        val found = problems("de", english, german).joinToString("\n")
        for (expected in listOf("a is missing", "e is not in the English file", "c is a different kind", "b takes")) assertTrue(found, expected in found)
    }

    @Test
    fun aPluralNeedsTheFormsOfItsLanguageAndItsPlaceholders() {
        val german = strings(
            """
            <string name="a">Hallo</string>
            <string name="b">%1${'$'}s hat %2${'$'}d</string>
            <plurals name="c"><item quantity="other">Ausgaben</item></plurals>
            """,
        )
        val found = problems("de", english, german).joinToString("\n")
        assertTrue(found, "c has the forms [other]" in found)
        assertTrue(found, "c (other) takes []" in found)
    }

    @Test
    fun aLanguageWithARegionMayLeaveOutTextsButNotChangeWhatItHas() {
        val swiss = strings(
            """
            <string name="a">Grüezi</string>
            <string name="b">%1${'$'}s hat %2${'$'}d</string>
            <string name="e">Zuviel</string>
            <plurals name="c"><item quantity="other">%d Auslagen</item></plurals>
            """,
        )
        assertEquals(emptyList<String>(), problems("de-CH", english, strings("""<string name="a">Grüezi</string>""")))
        assertEquals(emptyList<String>(), problems("de-CH", english, strings("")))
        val found = problems("de-CH", english, swiss).joinToString("\n")
        assertTrue(found, "e is not in the English file" in found)
        assertTrue(found, "c has the forms [other]" in found)
        assertTrue(found, "is missing" !in found)
    }

    @Test
    fun aGermanTextWithSzQuotesOrADecimalCommaNeedsASwissOne() {
        val german = strings(
            """
            <string name="a">Größe</string>
            <string name="b">gelesen als „%1${'$'}s“</string>
            <string name="c">wie 1,0710</string>
            <string name="d">Hallo</string>
            <plurals name="e"><item quantity="one">Ein Fuß</item><item quantity="other">%d Füße</item></plurals>
            """,
        )
        assertEquals(emptyList<String>(), swissProblems(strings("""<string name="d">Hallo</string>"""), strings("")))
        val missing = swissProblems(german, strings("""<string name="a">Grösse</string>""")).joinToString("\n")
        for (name in listOf("b", "c", "e")) assertTrue(missing, "$name has ß" in missing)
        assertTrue(missing, "a has" !in missing && "d has" !in missing)
        val swiss = strings("""<string name="a">Größe</string><string name="b">als «%1${'$'}s»</string><string name="c">wie 1,0710</string>""")
        val still = swissProblems(strings(""), swiss).joinToString("\n")
        assertTrue(still, "a still has" in still && "c still has" in still && "b still has" !in still)
    }

    @Test
    fun aSwissTextIsTheGermanOneInTheSwissSpelling() {
        val german = strings("""<string name="a">Größte „Zahl“: 1,5</string><string name="b">Größe</string>""")
        val swiss = """<string name="a">Grösste «Zahl»: 1.5</string>"""
        assertEquals(emptyList<String>(), swissProblems(german, strings(swiss + """<string name="b">Grösse</string>""")))
        val reworded = swissProblems(german, strings(swiss + """<string name="b">Die Grösse</string>"""))
        assertEquals(listOf("de-CH: b is not the German text with ss, «…» and decimal points"), reworded)
    }

    @Test
    fun theFolderOfALanguageIsItsTag() {
        assertEquals("de", folderTag("values-de"))
        assertEquals("de-CH", folderTag("values-de-rCH"))
    }

    @Test
    fun aLanguageWithoutItsPluralFormsListedIsReported() {
        assertTrue("xx: the plural forms" in problems("xx", english, english).first())
    }

    @Test
    fun theEnglishFileNeedsPositionsForSeveralPlaceholders() {
        assertEquals(listOf("x: more than one placeholder needs positions (%1\$s, %2\$d)"), problems(strings("""<string name="x">%s of %d</string>""")))
        assertEquals(emptyList<String>(), problems(strings("""<string name="x">100%% of %1${'$'}s and %2${'$'}d</string>""")))
    }

    @Test
    fun readsTheTextTheWayAaptDoes() {
        val text = strings("""<string name="x">  It\'s  a   "quoted  text"\nline \u00B7 100%%  </string>""").getValue("x") as Entry.Str
        assertEquals("It's a quoted  text\nline · 100%%", text.text)
    }
}
