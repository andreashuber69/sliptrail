package app.sliptrail.strings

import android.content.res.Resources
import app.sliptrail.text.UiText
import java.io.File
import java.util.Locale

/**
 * The resources of the app as the English file has them, for a test of a text that [app.sliptrail.text.UiText] makes:
 * it asserts the sentence that the user reads, and so also the plural form that was chosen.
 */
internal object EnglishResources : Resources(null, null, null) {
    private val entries = parseStrings(File("src/main/res/values/strings.xml"))

    private fun name(type: String, id: Int): String =
        Class.forName("app.sliptrail.R\$$type").fields.first { it.getInt(null) == id }.name

    @Deprecated("Deprecated in Java")
    override fun getString(id: Int, vararg formatArgs: Any?): String =
        String.format(Locale.ENGLISH, (entries.getValue(name("string", id)) as Entry.Str).text, *formatArgs)

    override fun getQuantityString(id: Int, quantity: Int, vararg formatArgs: Any?): String {
        val items = (entries.getValue(name("plurals", id)) as Entry.Plurals).items
        return String.format(Locale.ENGLISH, items.getValue(if (quantity == 1) "one" else "other"), *formatArgs)
    }
}

/** The text as the English file has it. */
internal fun UiText.english(): String = resolve(EnglishResources)

/** A prompt's title and body as the English file has them. */
internal fun Pair<UiText, UiText?>.english(): Pair<String, String?> = first.english() to second?.english()
