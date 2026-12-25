package app.sliptrail.strings

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Every language folder against the English one: the same keys, the same placeholders, the plural forms of the language. The folder of
 * a language with a region (values-de-rCH) holds only what differs, so it may leave keys out.
 */
class StringsTest {
    private val res = File("src/main/res")
    private val english = parseStrings(File(res, "values/strings.xml"))

    @Test
    fun theEnglishFileIsWellFormed() = assertEquals(emptyList<String>(), problems(english))

    @Test
    fun swissGermanHasATextWhereGermanIsNotSwiss() {
        val german = parseStrings(File(res, "values-de/strings.xml"))
        val swiss = parseStrings(File(res, "values-de-rCH/strings.xml"))
        assertEquals(emptyList<String>(), swissProblems(german, swiss))
    }

    @Test
    fun everyLanguageHasWhatEnglishHas() {
        val found = res.listFiles { file -> file.name.startsWith("values-") && File(file, "strings.xml").exists() }.orEmpty()
        val all = found.sortedBy { it.name }.flatMap { problems(folderTag(it.name), english, parseStrings(File(it, "strings.xml"))) }
        assertEquals(emptyList<String>(), all)
    }
}
