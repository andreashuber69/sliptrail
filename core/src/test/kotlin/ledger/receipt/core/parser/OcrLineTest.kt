package ledger.receipt.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals

class OcrLineTest {
    @Test
    fun formatAndParseRoundTrip() {
        val lines = listOf(
            OcrLine("SUMME EUR", Box(123, 607, 287, 645), -2.4f),
            OcrLine("a | in the text", Box(0, 0, 10, 10)),
        )
        assertEquals(lines, OcrLine.parse(OcrLine.format(lines)))
    }

    @Test
    fun parseSkipsCommentsAndBlankLines() {
        val parsed = OcrLine.parse("# a comment\n\n470 289 543 320 -2.6|3,20\n")
        assertEquals(listOf(OcrLine("3,20", Box(470, 289, 543, 320), -2.6f)), parsed)
    }
}
