package app.sliptrail.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MerchantTest {
    private val items = arrayOf("Brot 3,20", "Milch 1,49", "Käse 4,58", "Summe 9,27")

    private fun merchant(vararg rows: String) = parseReceipt(OcrLine.stack(rows.joinToString("\n")), testToday).merchant

    /** The merchant of rows printed 10 pixels tall, or twice that for a row that starts with `^`, as a cash register prints a heading. */
    private fun printed(vararg rows: String) = printed(rows.map { it.removePrefix("^") to if (it.startsWith('^')) 20 else 10 })

    /** The merchant of rows printed as tall as given, in pixels. */
    private fun printed(rows: List<Pair<String, Int>>): Field<String>? {
        var top = 0
        val lines = rows.map { (text, height) -> OcrLine(text, Box(0, top, 600, top + height)).also { top += height + 10 } }
        return parseReceipt(lines, testToday).merchant
    }

    @Test
    fun largePrintThatStandsOutAtTheTopIsTheMerchant() {
        val merchant = printed("Herzlich willkommen", "^BEISPIEL", "Filiale Musterstadt", "Musterweg 2, 8000 Zürich", *items)
        assertEquals("BEISPIEL", merchant?.value)
        assertEquals(Confidence.MEDIUM, merchant?.confidence)
        assertEquals(listOf("BEISPIEL"), merchant?.evidence?.lines?.map { it.text })
    }

    @Test
    fun withoutLargePrintTheFirstRowThatMayBeANameIsAGuess() {
        val merchant = merchant("Kassenbon", "Bäckerei Beispiel", "Filiale Musterstadt", *items)
        assertEquals("Bäckerei Beispiel", merchant?.value)
        assertEquals(Confidence.LOW, merchant?.confidence)
        assertEquals("the first line at the top that looks like a name; none is printed larger", merchant?.evidence?.reason?.english)
    }

    @Test
    fun largePrintThatDoesNotStandOutIsAGuess() {
        // A name and its slogan alike, and a register number as large as the name.
        for (top in listOf(listOf("^BEISPIEL", "^Frisch jeden Tag"), listOf("^Kasse 3", "^BEISPIEL"))) {
            val merchant = printed(*top.toTypedArray(), *items)
            assertEquals("BEISPIEL", merchant?.value, top.toString())
            assertEquals(Confidence.LOW, merchant?.confidence, top.toString())
            assertEquals("a line in large print, but others at the top are about as large", merchant?.evidence?.reason?.english)
        }
    }

    @Test
    fun largePrintBelowALineThatMayBeTheNameIsAGuess() {
        // A section heading in double size above a restaurant bill's items, below the shop's name in plain print.
        val merchant = printed("Gasthof Beispiel", "Dorfplatz 3, 6020 Innsbruck", "Tisch 4   08.12.2026 19:42", "^SPEISEN", *items)
        assertEquals("SPEISEN", merchant?.value)
        assertEquals(Confidence.LOW, merchant?.confidence)
        assertEquals("a line in large print, but a line above it may be the name", merchant?.evidence?.reason?.english)
    }

    @Test
    fun largePrintBelowARowWithANumberIsAGuess() {
        // The name's row has a number or a comma, so that only the heading below it may be a name.
        for (top in listOf(
            listOf("Bäckerei Beispiel, Hauptstr. 5", "^SPEISEN"),
            listOf("Dorfplatz 3, 6020 Innsbruck", "^Außer Haus"),
            listOf("Beispiel 24", "Dorfplatz 3, 6020 Innsbruck", "^SPEISEN"),
        )) {
            val merchant = printed(*top.toTypedArray(), *items)
            assertEquals(top.last().removePrefix("^"), merchant?.value, top.toString())
            assertEquals(Confidence.LOW, merchant?.confidence, top.toString())
            assertEquals("a line in large print, but a line above it may be the name", merchant?.evidence?.reason?.english)
        }
    }

    @Test
    fun onAPhotoTiltedOver30DegreesLargePrintIsAGuess() {
        // The two rows in large print merge into one that seems to stand out, as text heights then come from the boxes.
        val receipt = listOf("^      BEISPIEL", "^   FRISCH JEDEN TAG", "  Musterweg 2, 8000 Zürich", "", *items)
        for (angle in listOf(-40.0, 40.0)) {
            val merchant = parseReceipt(drawReceipt(receipt, angle, 1), testToday).merchant
            assertEquals(Confidence.LOW, merchant?.confidence, "$angle°")
            assertEquals("the largest print at the top, but the photo is too tilted to compare print sizes", merchant?.evidence?.reason?.english)
        }
    }

    @Test
    fun printALittleLargerThanTheRestIsAGuess() {
        // Text heights solved from photos of plain print spread about this far.
        for (top in listOf(
            listOf("Gasthof Beispiel" to 16, "Dorfplatz 3, 6020 Innsbruck" to 10),
            listOf("Gasthof Beispiel" to 20, "Dorfplatz 3, 6020 Innsbruck" to 14),
        )) {
            val merchant = printed(top + items.map { it to 10 })
            assertEquals("Gasthof Beispiel", merchant?.value, top.toString())
            assertEquals(Confidence.LOW, merchant?.confidence, top.toString())
        }
    }

    @Test
    fun linesWithoutHeightAreAGuess() {
        // Only made by hand: ML Kit's lines without a box are dropped.
        for (height in listOf(0, -10)) {
            val merchant = printed(listOf("BEISPIEL", "Filiale Musterstadt", *items).map { it to height })
            assertEquals("BEISPIEL", merchant?.value, "$height")
            assertEquals(Confidence.LOW, merchant?.confidence, "$height")
        }
    }

    @Test
    fun smallPrintInTheRowOfALogoIsNoPartOfTheName() {
        // The logo's box reaches down into the slogan's line, which joins its row.
        val lines = listOf(
            OcrLine("BEISPIEL", Box(300, 0, 900, 200)),
            OcrLine("Frisch jeden Tag.", Box(0, 140, 400, 200)),
            OcrLine("Filiale Musterstadt", Box(0, 230, 400, 290)),
        ) + items.mapIndexed { i, item -> OcrLine(item, Box(0, 320 + 90 * i, 600, 380 + 90 * i)) }
        val merchant = parseReceipt(lines, testToday).merchant
        assertEquals("BEISPIEL", merchant?.value)
        assertEquals(Confidence.MEDIUM, merchant?.confidence)
        assertEquals(listOf("BEISPIEL"), merchant?.evidence?.lines?.map { it.text })
    }

    @Test
    fun aNumberInSmallPrintLeftOutOfALargeRowMakesItAGuess() {
        // The box of a large slogan reaches up into the line above it, which may be the name, and joins its row.
        val lines = listOf(
            OcrLine("Beispiel 24", Box(0, 100, 400, 140)),
            OcrLine("FRISCH JEDEN TAG", Box(0, 120, 900, 320)),
            OcrLine("Filiale Musterstadt", Box(0, 350, 400, 390)),
        ) + items.mapIndexed { i, item -> OcrLine(item, Box(0, 420 + 70 * i, 600, 460 + 70 * i)) }
        val merchant = parseReceipt(lines, testToday).merchant
        assertEquals(Confidence.LOW, merchant?.confidence, merchant?.value)
    }

    @Test
    fun aRowWhoseLargestPrintIsNoNameStaysWhole() {
        // A sign taller than the name beside it, and a heading in large print below.
        val lines = listOf(
            OcrLine("Gasthof Beispiel", Box(0, 15, 400, 55)),
            OcrLine("&", Box(420, 0, 460, 70)),
            OcrLine("SPEISEN", Box(0, 90, 700, 250)),
        ) + items.mapIndexed { i, item -> OcrLine(item, Box(0, 280 + 70 * i, 600, 320 + 70 * i)) }
        val merchant = parseReceipt(lines, testToday).merchant
        assertEquals("Gasthof Beispiel &", merchant?.value)
        assertEquals(Confidence.LOW, merchant?.confidence)
    }

    @Test
    fun aRowKeptWholeBesideLargePrintIsAGuess() {
        // A logo of one letter, whose box reaches down into the slogan's line, and the name in plain print below.
        val lines = listOf(
            OcrLine("B", Box(300, 0, 500, 200)),
            OcrLine("frisch jeden Tag", Box(0, 140, 400, 200)),
            OcrLine("Bäckerei Beispiel", Box(0, 230, 400, 290)),
        ) + items.mapIndexed { i, item -> OcrLine(item, Box(0, 320 + 90 * i, 600, 380 + 90 * i)) }
        val merchant = parseReceipt(lines, testToday).merchant
        assertEquals(Confidence.LOW, merchant?.confidence, merchant?.value)
        assertEquals("large print at the top, but with smaller print beside it", merchant?.evidence?.reason?.english)
    }

    @Test
    fun smallPrintBesidePlainPrintStays() {
        // Words of one size can differ by more than STANDS_OUT where only some have descenders.
        val lines = listOf(
            OcrLine("Gasthof", Box(0, 0, 300, 40)),
            OcrLine("Beispiel", Box(320, 0, 700, 64)),
        ) + items.mapIndexed { i, item -> OcrLine(item, Box(0, 90 + 70 * i, 600, 130 + 70 * i)) }
        assertEquals("Gasthof Beispiel", parseReceipt(lines, testToday).merchant?.value)
    }

    @Test
    fun aHeadingInLargePrintIsNoName() {
        val merchant = printed("^QUITTUNG", "Gasthof Beispiel", *items)
        assertEquals("Gasthof Beispiel", merchant?.value)
        assertEquals(Confidence.LOW, merchant?.confidence)
    }

    @Test
    fun rowsThatAreNoNameDontCount() {
        for (row in listOf(
            "Bahnhofstrasse 1", "8001 Zürich", "Hafenstrasse, Musterstadt", "Tel. 044 123 45 67", "CHE-***.***.*** MWST",
            "www.beispiel.ch", "beispiel.de", "info@beispiel.ch", "Datum 08.12.2026 14:37", "Kasse 3 Bon 1234", "EUR",
            "Rechnung", "RECEIPT", "*** KOPIE ***", "Öffnungszeiten", "Es bediente Sie: Kim", "Artikel Betrag", "Welcome",
            "Beispiel 24", "B", "Zwischenrechnung", "KASSENQUITTUNG", "Kundenkopie", "Buchungsbestätigung", "ORDER CONFIRMATION",
            "BARVERKAUF", "Bestellung", "Grüezi", "Hallo", "Bonjour", "Hello", "di vendita o prestazione", "1x Currywurst Pommes",
        )) {
            assertNull(merchant(row, *items), row)
        }
    }

    @Test
    fun aZeroBesideLettersIsAnO() {
        for ((read, name) in listOf(
            "0STERIA ESEMPIO" to "OSTERIA ESEMPIO", "Trattoria R0ma" to "Trattoria Roma", "BISTR0 BEISPIEL" to "BISTRO BEISPIEL",
            "Bistr0 Beispiel" to "Bistro Beispiel", "Pizzeria 0lympia" to "Pizzeria Olympia",
            // Runs of them, which a row with one digit at most did not let through.
            "B00KSHOP BEISPIEL" to "BOOKSHOP BEISPIEL", "B00kshop Beispiel" to "Bookshop Beispiel", "BISTR00 BEISPIEL" to "BISTROO BEISPIEL",
            "00psala Beispiel" to "Oopsala Beispiel", "Trattoria R0ma B00kshop" to "Trattoria Roma Bookshop",
        )) {
            val merchant = merchant(read, *items)
            assertEquals(name, merchant?.value, read)
            assertEquals(listOf(read), merchant?.evidence?.lines?.map { it.text }, read)
        }
    }

    @Test
    fun wordsThatAreNoNameStayNoNameWithZeroesForO() {
        for (row in listOf("ST0RN0", "D0CUMENT0 C0MMERCIALE", "P0KLADNI D0KLAD", "B0NJ0UR", "KASSENB0N", "C0PY", "T0TAL")) {
            assertEquals("Bäckerei Beispiel", merchant(row, "Bäckerei Beispiel", *items)?.value, row)
        }
    }

    @Test
    fun aZeroBesideADigitIsNoO() {
        // Zeroes after a digit are part of a number, which no name has.
        for (read in listOf("Filiale 100A", "B100 Beispiel", "Kasse A1000")) {
            assertNull(merchant(read, *items), read)
        }
    }

    @Test
    fun noSpaceBeforeTheApostropheOfAPossessive() {
        for ((read, name) in listOf(
            "Mario 's Pizza" to "Mario's Pizza", "Mario ’s Pizza" to "Mario’s Pizza", "MARIO 'S PIZZA" to "MARIO'S PIZZA",
            "Fish 'n' Chips Beispiel" to "Fish 'n' Chips Beispiel", "Mario 'sche Pizza" to "Mario 'sche Pizza",
            "Hotel 's-Hertogenbosch" to "Hotel 's-Hertogenbosch",
        )) {
            assertEquals(name, merchant(read, *items)?.value, read)
        }
    }

    @Test
    fun onlyTheRowsAboveTheFirstPriceCount() {
        assertNull(merchant("Brot 3,20", "Beispiel Markt", "Summe 3,20"))
    }

    @Test
    fun onlyTheFirstRowsCount() {
        val address = List(8) { "Musterweg ${it + 1}" }
        assertNull(merchant(*address.toTypedArray(), "Beispiel Markt", *items))
        assertEquals("Beispiel Markt", merchant(*address.drop(1).toTypedArray(), "Beispiel Markt", *items)?.value)
    }
}
