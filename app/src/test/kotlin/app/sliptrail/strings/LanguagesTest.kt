package app.sliptrail.strings

import app.sliptrail.ui.Language
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/** The places that name a language, side by side: what the app is translated into, what Android offers, and what Settings lists. */
class LanguagesTest {
    private val res = File("src/main/res")

    @Test
    fun theLanguagesOfSettingsAreTheFoldersOfTheTextsAndTheEntriesOfLocalesConfig() {
        val folders = res.listFiles { file -> file.name.startsWith("values-") && File(file, "strings.xml").exists() }.orEmpty().map { folderTag(it.name) }
        val offered = Regex("""<locale android:name="([^"]+)"""").findAll(File(res, "xml/locales_config.xml").readText()).map { it.groupValues[1] }.toList()
        val listed = Language.entries.map { it.tag }
        assertEquals("the folders of the texts", listed.sorted(), (folders + "en").sorted())
        assertEquals("locales_config.xml", listed.sorted(), offered.sorted())
        assertEquals("PLURAL_FORMS", PLURAL_FORMS.keys.sorted(), listed.map { it.substringBefore('-') }.distinct().sorted())
    }
}
