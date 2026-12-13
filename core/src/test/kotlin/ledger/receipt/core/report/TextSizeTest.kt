package ledger.receipt.core.report

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import ledger.receipt.core.parser.Box
import ledger.receipt.core.parser.OcrLine

/** [count] lines of [characters] characters each, all [height] pixels tall. */
private fun lines(count: Int, characters: Int, height: Int, angle: Float = 0f) =
    (0 until count).map { OcrLine("x".repeat(characters), Box(0, it * 2 * height, characters * height / 2, it * 2 * height + height), angle) }

private fun text(vararg lines: List<OcrLine>) = OcrLine.format(lines.flatMap { it })

class TextSizeTest {
    @Test
    fun readsTheHeightOfUprightLines() {
        assertEquals(40f, smallTextHeight(lines(10, 30, 40)))
    }

    @Test
    fun ignoresAFewLinesOfFinePrint() {
        // 3 of 63 lines, 3 percent of the characters
        assertEquals(50f, smallTextHeight(lines(60, 30, 50) + lines(3, 20, 20)))
    }

    @Test
    fun countsFinePrintThatFillsMoreThanAShareOfTheReceipt() {
        // 30 percent of the characters
        assertEquals(20f, smallTextHeight(lines(10, 30, 50) + lines(10, 13, 20)))
    }

    @Test
    fun ignoresLinesOfTwoCharactersAndEmptyReceipts() {
        assertEquals(50f, smallTextHeight(lines(10, 30, 50) + lines(5, 2, 5)))
        assertNull(smallTextHeight(lines(5, 2, 5)))
        assertNull(smallTextHeight(emptyList()))
    }

    @Test
    fun seesThroughTheBoxOfATiltedLine() {
        // 40 pixels of text, 2000 pixels long, tilted by 5 degrees: the box is 1996 by 214
        for (angle in listOf(5f, -5f, 185f)) {
            val tilted = OcrLine("x".repeat(60), Box(0, 0, 1996, 214), angle)
            assertEquals(40f, smallTextHeight(listOf(tilted))!!, 1f, "$angle degrees")
        }
    }

    @Test
    fun leavesOutLinesThatAreTiltedTooFar() {
        assertNull(smallTextHeight(lines(10, 30, 40, angle = 45f)))
        assertNull(smallTextHeight(lines(10, 30, 40, angle = 90f)))
    }

    @Test
    fun givesAnA4BillAPageOfItsOwn() {
        // A photo of 3000 by 4000 pixels in a half page is 249.5 points wide, on a page 515 or 726 wide or tall
        val bill = text(lines(80, 60, 40))
        assertTrue(needsFullPage(bill, halfScale = 249.5f / 3000, fullScale = 726f / 4000))
    }

    @Test
    fun keepsATillSlipWhoseTextIsBigEnoughInItsHalfPage() {
        // 1200 pixels wide with 40 pixel text: 249.5 / 1200 points per pixel, 10.4 points of font size
        val slip = text(lines(40, 30, 40))
        assertFalse(needsFullPage(slip, halfScale = 249.5f / 1200, fullScale = 515f / 1200))
    }

    @Test
    fun keepsAWideTillSlipWhoseTextIsEightAndAHalfPoints() {
        // 1468 pixels wide with 40 pixel text: 249.5 / 1468 points per pixel, 8.5 points of font size; a page enlarges it 2.1 times
        val slip = text(lines(40, 30, 40))
        assertFalse(needsFullPage(slip, halfScale = 249.5f / 1468, fullScale = 515f / 1468))
    }

    @Test
    fun keepsATillSlipWithAFewLinesOfFinePrint() {
        val slip = text(lines(40, 30, 40), lines(3, 25, 20))
        assertFalse(needsFullPage(slip, halfScale = 249.5f / 1200, fullScale = 515f / 1200))
    }

    @Test
    fun keepsAReceiptThatAPageWouldNotEnlarge() {
        // A narrow slip is as tall as the page already: small text, but a page of its own would print it just as small
        val narrow = text(lines(40, 30, 30))
        assertFalse(needsFullPage(narrow, halfScale = 145f / 800, fullScale = 145f / 800))
    }

    @Test
    fun keepsAnExpenseWithoutReadableLines() {
        assertFalse(needsFullPage(null, 0.05f, 0.2f))
        assertFalse(needsFullPage("", 0.05f, 0.2f))
        assertFalse(needsFullPage("not an OCR line", 0.05f, 0.2f))
        assertFalse(needsFullPage("0 0 10 x 0.0|text", 0.05f, 0.2f))
    }
}
