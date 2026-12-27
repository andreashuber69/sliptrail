package app.sliptrail.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals

class PayeeTest {
    private val invoice = listOf("Seite 1 / 1", "Rechnung Nr. 10000001", "Herr", "Max Beispiel", "8001 Musterstadt", "Total CHF 39.00")

    private fun slip(heading: String, vararg below: String) = listOf("Zahlteil", heading, *below, "Beispielstrasse 1", "8000 Musterstadt")

    /** The merchant of rows without positions, as Android 15 gives the text of a PDF. */
    private fun merchant(rows: List<String>) = parseReceipt(OcrLine.stack(rows.joinToString("\n")), testToday).merchant

    @Test
    fun thePayeeOfAPaymentSlipIsAGuess() {
        val iban = "CH93 0076 2011 6238 5295 7"
        for (heading in listOf(
            "Konto / Zahlbar an", "Compte / Payable à", "Conto / Pagabile a", "Account / Payable to", "Conto / Da pajar a", "Konto/Zahlbar an",
        )) {
            val merchant = merchant(invoice + slip(heading, iban, "Musterwerk 24 AG"))
            assertEquals("Musterwerk 24 AG", merchant?.value, heading)
            assertEquals(Confidence.LOW, merchant?.confidence, heading)
            assertEquals(listOf(heading, "Musterwerk 24 AG"), merchant?.evidence?.lines?.map { it.text })
            assertEquals("the payee of the payment slip, who may not be the shop", merchant?.evidence?.reason?.english)
        }
    }

    @Test
    fun onlyTheLinesOfASlipNameAPayee() {
        for (rows in listOf(
            // The headings of who pays, whose name is right below them in a real slip.
            slip("Zahlbar durch", "CH93 0076 2011 6238 5295 7", "Musterwerk AG"),
            slip("Pagabile da", "CH93 0076 2011 6238 5295 7", "Musterwerk AG"),
            slip("Da pajar da", "CH93 0076 2011 6238 5295 7", "Musterwerk AG"),
            // An invoice's own payment details.
            slip("Zahlbar an Musterwerk AG", "CH93 0076 2011 6238 5295 7", "Zahlbar innert 30 Tagen"),
            slip("Zahlbar an:", "CH93 0076 2011 6238 5295 7", "Zahlbar innert 30 Tagen"),
            slip("Zahlbar an:", "CH93 0076 2011 6238 5295 7", "Beispielbank Musterstadt"),
            slip("Payable to:", "CH93 0076 2011 6238 5295 7", "BIC: MUSTCHZZXXX"),
            slip("Account / Payable to", "Musterwerk AG", "Beispielstrasse 1"),
            // An account that is not Swiss has no such slip.
            slip("Account / Payable to", "DE89 3704 0044 0532 0130 00", "Musterwerk AG"),
            // Nothing below the account.
            listOf("Konto / Zahlbar an", "CH93 0076 2011 6238 5295 7"),
        )) {
            assertEquals("Herr", merchant(invoice + rows)?.value, rows.toString())
        }
    }

    @Test
    fun largePrintThatStandsOutWinsOverThePayee() {
        val logo = OcrLine("MUSTERWERK", Box(0, 0, 400, 25))
        val rest = OcrLine.stack((invoice + slip("Konto / Zahlbar an", "CH93 0076 2011 6238 5295 7", "Inkasso Beispiel AG")).joinToString("\n"))
        val merchant = parseReceipt(listOf(logo) + rest.map { it.copy(box = with(it.box) { Box(left, top + 40, right, bottom + 40) }) }, testToday).merchant
        assertEquals("MUSTERWERK", merchant?.value)
        assertEquals(Confidence.MEDIUM, merchant?.confidence)
    }
}
