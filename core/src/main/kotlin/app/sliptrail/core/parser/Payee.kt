package app.sliptrail.core.parser

import app.sliptrail.core.parser.Confidence.LOW
import app.sliptrail.core.parser.Reason.Key
import kotlin.math.abs

/**
 * Finds who is paid by the payment slip of a Swiss QR-bill, photographed or in a PDF. SIX's Implementation Guidelines
 * for the QR-bill fix the slip's headings in every language (Annex C) and the lines below this one: the IBAN, which is
 * always Swiss or Liechtenstein's, then the payee's name, then the address. LOW, since a billing company may collect
 * the money for the shop. Of a name over two lines, only the first is read.
 */
internal fun findPayee(layout: Layout): Field<String>? {
    val lines = layout.rows.flatten().sortedBy(layout::middle)
    return lines.firstNotNullOfOrNull { heading ->
        if (!payeeHeading.containsMatchIn(normalize(heading.text))) return@firstNotNullOfOrNull null
        // The slip stands beside its receipt, and both have the heading: the lines below it are those of its column.
        val below = lines.filter {
            layout.middle(it) > layout.middle(heading) && abs(layout.left(it) - layout.left(heading)) <= 2 * layout.textHeight(heading)
        }
        val name = below.getOrNull(1)?.takeIf { it.text.count(Char::isLetter) >= 2 && swissIban.containsMatchIn(below[0].text) }
        name?.let { Field(cleaned(it.text.trim()), LOW, Evidence(listOf(heading, it), Reason(Key.NAME_PAYEE))) }
    }
}

/** Whether this merchant is the payee that [findPayee] read, rather than a name at the top of the receipt. */
internal val Field<String>?.isPayee get() = this?.evidence?.reason?.key == Key.NAME_PAYEE

// "Konto / Zahlbar an", "Compte / Payable à", "Conto / Pagabile a", "Account / Payable to", "Conto / Da pajar a". Not
// "Zahlbar an:", which an invoice may print above payment details of its own, whose lines have any order, nor the headings
// of who pays, "Pagabile da" and "Da pajar da".
private val payeeHeading =
    Regex("(?:konto|compte|conto|account)\\W*(?:zahlbar\\s*an|payable\\s*(?:a|to)|(?:pagabile|da\\s*pajar)\\s+a)\\W*$")

// "CH93 0076 2011 6238 5295 7", with OCR's O and l for digits.
private val swissIban = Regex("^\\s*(?:CH|LI)\\s?[\\dOIl]{2}(?:\\s?[\\p{L}\\d]){10}")
