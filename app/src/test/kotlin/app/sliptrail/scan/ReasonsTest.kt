package app.sliptrail.scan

import app.sliptrail.core.parser.Reason
import app.sliptrail.core.parser.Reason.Key
import app.sliptrail.strings.Entry
import app.sliptrail.strings.english
import app.sliptrail.strings.parseStrings
import app.sliptrail.strings.placeholders
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/** The review screen's English for the parser's reasons is the parser's own, which the misread report shows. */
class ReasonsTest {
    private val strings = parseStrings(File("src/main/res/values/strings.xml"))

    /** A reason with [key] and arguments of the kinds that its English resource takes; for a key that counts, at one and at three. */
    private fun samples(key: Key): List<Reason> {
        val text = when (val entry = strings.getValue("reason_${key.name.lowercase()}")) {
            is Entry.Str -> entry.text
            is Entry.Plurals -> entry.items.getValue("other")
        }
        val args = placeholders(text).sortedBy { it.position }.map { if (it.conversion == 'd') 3 else "CHF" }
        return if (key.counts) listOf(1, 3).map { Reason(key, listOf(it) + args.drop(1)) } else listOf(Reason(key, args))
    }

    @Test
    fun everyKeyReadsAsTheParserWritesIt() {
        for (reason in Key.entries.flatMap(::samples)) assertEquals(reason.english, reason.uiText().english())
    }

    @Test
    fun aReasonMadeOfReasonsReadsAsTheParserWritesIt() {
        val checks = Reason(Key.LIST, listOf(Reason(Key.CASH_MINUS_CHANGE), Reason(Key.ITEMS_SUM, listOf(1))))
        val total = Reason(
            Key.AND,
            listOf(
                Reason(Key.AND, listOf(Reason(Key.LABELLED, listOf("summe")), Reason(Key.MATCHES, listOf(checks)))),
                Reason(Key.IGNORING, listOf(Reason(Key.LIST, listOf("EUR", "USD")))),
            ),
        )
        val reason = Reason(Key.ON_PAGE, listOf(Reason(Key.AND, listOf(total, Reason(Key.PAGE_LARGER_AMOUNT, listOf(1)))), 2))

        val expected = "labelled “summe”; matches cash minus change, sum of 1 item; ignoring amounts in EUR, USD; " +
            "page 1 shows a larger amount (page 2)"
        assertEquals(expected, reason.english)
        assertEquals(expected, reason.uiText().english())
    }
}
