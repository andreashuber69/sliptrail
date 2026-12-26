package app.sliptrail.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals

class LayoutTest {
    private fun rows(lines: List<OcrLine>) = layoutRows(lines).rows.map { row -> row.joinToString(" / ") { it.text } }

    @Test
    fun pairsLabelsWithAmountsOnATiltedPhoto() {
        // ML Kit's order for part of the G0 sample, which is turned 2.3° counterclockwise: the amounts
        // at the right sit higher in the image than their labels.
        val lines = OcrLine.parse(
            """
            110 307 182 337 -2.4|Brot
            123 607 287 645 -2.4|SUMME EUR
            125 657 180 690 -2.0|Bar
            470 289 543 320 -2.6|3,20
            466 597 556 632 -2.3|23,45
            468 642 558 676 -2.2|30,00
            """.trimIndent(),
        )
        assertEquals(listOf("Brot / 3,20", "SUMME EUR / 23,45", "Bar / 30,00"), rows(lines))
    }

    @Test
    fun keepsRowsApartOnAPhotoTurned34Degrees() {
        // The lines' boxes are then about three times as tall as their text and overlap their neighbors.
        val receipt = listOf(
            "Total in Schweizer Franken      29.50",
            "Bar in Schweizer Franken        29.50",
            "Total in Euro zum Tageskurs     34.30",
        )
        val rows = rows(drawReceipt(receipt, -34.0, 1))
        assertEquals(
            listOf(
                "Total in Schweizer Franken / 29.50",
                "Bar in Schweizer Franken / 29.50",
                "Total in Euro zum Tageskurs / 34.30",
            ),
            rows,
        )
    }

    @Test
    fun keepsCloseRowsApart() {
        val lines = listOf(
            OcrLine("Milch", Box(10, 100, 80, 130)),
            OcrLine("1,49", Box(300, 102, 360, 132)),
            OcrLine("Brot", Box(10, 140, 70, 170)),
            OcrLine("3,20", Box(300, 138, 360, 168)),
        )
        assertEquals(listOf("Milch / 1,49", "Brot / 3,20"), rows(lines.reversed()))
    }

    @Test
    fun stackedPlainTextKeepsItsLines() {
        assertEquals(listOf("Brot", "SUMME EUR 3,20"), rows(OcrLine.stack("Brot\nSUMME EUR 3,20")))
    }

    @Test
    fun ignoresBlankLines() {
        assertEquals(emptyList(), rows(listOf(OcrLine(" ", Box(0, 0, 10, 10)))))
    }
}
