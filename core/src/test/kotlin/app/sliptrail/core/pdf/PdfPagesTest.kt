package app.sliptrail.core.pdf

import app.sliptrail.core.parser.Box
import app.sliptrail.core.parser.OcrLine
import app.sliptrail.core.parser.loadFixtures
import app.sliptrail.core.report.PhotoSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PdfPagesTest {
    private val receipt = "Cafe Beispiel Wien 08.12.2026 Summe EUR 12,60 Bar 20,00"

    private fun rect(left: Float, top: Float, right: Float, bottom: Float) = PageRect(left, top, right, bottom)

    @Test
    fun drawsAPageAt150DpiAndKeepsLongSlipsInside() {
        assertEquals(PhotoSize(1240, 1754), renderSize(595, 842, 4096))
        assertEquals(PhotoSize(1275, 1650), renderSize(612, 792, 4096))
        // A slip 40 mm by 600 mm still fits at 150 dpi; one 1500 mm long is drawn smaller, to 4096 pixels.
        assertEquals(PhotoSize(235, 3544), renderSize(113, 1701, 4096))
        assertEquals(PhotoSize(109, 4096), renderSize(113, 4250, 4096))
        assertEquals(PhotoSize(1, 1), renderSize(1, 1, 1))
        assertFailsWith<IllegalArgumentException> { renderSize(0, 842, 4096) }
    }

    @Test
    fun readsOnlyThePagesThatFit() {
        assertEquals(3, pagesToRead(3, 10))
        assertEquals(10, pagesToRead(12, 10))
        assertEquals(4, pagesToRead(12, 4))
        assertEquals(0, pagesToRead(12, 0))
        assertEquals(0, pagesToRead(12, -1))
        assertEquals(0, pagesToRead(0, 10))
    }

    @Test
    fun recognisesAPdfByItsHeader() {
        assertTrue(hasPdfHeader("%PDF-1.7\n%\u00e2\u00e3".toByteArray(Charsets.ISO_8859_1)))
        assertTrue(hasPdfHeader("junk\r\n%PDF-1.4".toByteArray()))
        assertFalse(hasPdfHeader(ByteArray(0)))
        assertFalse(hasPdfHeader(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())), "a JPEG")
        assertFalse(hasPdfHeader("PK\u0003\u0004".toByteArray()), "a ZIP")
        assertFalse(hasPdfHeader(ByteArray(2000) + "%PDF-1.7".toByteArray()), "the mark far into the file")
    }

    @Test
    fun turnsRunsIntoLinesInPixels() {
        val lines = textLayerLines(
            listOf(
                TextRun("Cafe Beispiel Wien", listOf(rect(10f, 10.2f, 100f, 20f))),
                TextRun("Summe EUR 12,60", listOf(rect(10f, 30f, 80.4f, 40f))),
                TextRun("08.12.2026 Bar 20,00", listOf(rect(10f, 50f, 90f, 60f))),
            ),
            scale = 2.0833f,
        )
        assertNotNull(lines)
        assertEquals(listOf("Cafe Beispiel Wien", "Summe EUR 12,60", "08.12.2026 Bar 20,00"), lines.map { it.text })
        assertEquals(Box(20, 21, 209, 42), lines[0].box)
        assertEquals(Box(20, 62, 168, 84), lines[1].box)
        assertTrue(lines.all { it.angle == 0f })
    }

    @Test
    fun scalesAcrossAndDownSeparately() {
        val lines = textLayerLines(listOf(TextRun(receipt, listOf(rect(10f, 10f, 100f, 20f)))), scale = 2f, scaleY = 3f)
        assertNotNull(lines)
        assertEquals(listOf(Box(20, 30, 200, 60)), lines.map { it.box })
    }

    @Test
    fun leavesOutTextBeyondTheImageAndCutsOffWhatReachesOverItsEdge() {
        val lines = textLayerLines(
            listOf(
                TextRun(receipt, listOf(rect(10f, 10f, 100f, 20f))),
                TextRun("Cafe Beispiel Wien", listOf(rect(80f, 40f, 160f, 60f))),
                TextRun("Summe EUR 12,60", listOf(rect(-50f, -30f, 30f, 5f))),
                TextRun("Hidden Text Below The Page", listOf(rect(10f, 120f, 90f, 130f))),
                TextRun("Hidden Text To The Right", listOf(rect(130f, 10f, 190f, 20f))),
            ),
            scale = 1f,
            width = 120,
            height = 100,
        )
        assertNotNull(lines)
        assertEquals(listOf(Box(10, 10, 100, 20), Box(80, 40, 120, 60), Box(0, 0, 30, 5)), lines.map { it.box })
    }

    @Test
    fun givesEveryLineOfARunItsOwnRectangle() {
        val lines = textLayerLines(
            listOf(TextRun("Cafe Beispiel Wien\r\n\nSumme EUR 12,60\n08.12.2026 Bar 20,00", listOf(rect(0f, 0f, 90f, 10f), rect(0f, 12f, 70f, 22f), rect(0f, 24f, 80f, 34f)))),
            scale = 1f,
        )
        assertNotNull(lines)
        assertEquals(listOf(0, 12, 24), lines.map { it.box.top })
        assertEquals(listOf("Cafe Beispiel Wien", "Summe EUR 12,60", "08.12.2026 Bar 20,00"), lines.map { it.text })
    }

    @Test
    fun joinsTheRectanglesOfOneLine() {
        val lines = textLayerLines(listOf(TextRun(receipt, listOf(rect(10f, 10f, 50f, 20f), rect(50f, 11f, 120f, 22f)))), scale = 1f)
        assertNotNull(lines)
        assertEquals(listOf(Box(10, 10, 120, 22)), lines.map { it.box })
    }

    @Test
    fun givesUpThePageWhenARunDoesNotFitItsRectangles() {
        val good = TextRun(receipt, listOf(rect(0f, 0f, 100f, 10f)))
        // Two lines but one rectangle, three rectangles for two lines.
        assertNull(textLayerLines(listOf(good, TextRun("one\ntwo", listOf(rect(0f, 20f, 100f, 30f)))), 1f))
        assertNull(textLayerLines(listOf(good, TextRun("one\ntwo", List(3) { rect(0f, 20f, 100f, 30f) })), 1f))
        assertNotNull(textLayerLines(listOf(good, TextRun("   \n ", emptyList())), 1f))
    }

    @Test
    fun stacksTheLinesOfALayerWithoutRectangles() {
        // What Android 15 gives for a page: its whole text in one run, without a single rectangle.
        val text = "Cafe Beispiel Wien\r\n\nSumme EUR 12,60\n08.12.2026 Bar 20,00"
        val expected = OcrLine.stack("Cafe Beispiel Wien\nSumme EUR 12,60\n08.12.2026 Bar 20,00")
        assertEquals(expected, textLayerLines(listOf(TextRun(text, emptyList())), scale = 2f, width = 50, height = 50))
        // Runs follow one another; an empty one is nothing; one run lacking rectangles takes the positions of all.
        val runs = listOf(TextRun("Cafe Beispiel Wien", listOf(rect(0f, 90f, 100f, 100f))), TextRun("  ", emptyList()), TextRun("Summe EUR 12,60\n08.12.2026 Bar 20,00", emptyList()))
        assertEquals(expected, textLayerLines(runs, 1f))
        assertNull(textLayerLines(listOf(TextRun("Summe 12,60", emptyList())), 1f), "too little text")
    }

    @Test
    fun givesUpThePageOnARectangleWithoutArea() {
        val good = TextRun(receipt, listOf(rect(0f, 0f, 100f, 10f)))
        assertNull(textLayerLines(listOf(good, TextRun("flat", listOf(rect(0f, 20f, 100f, 20f)))), 1f))
        assertNull(textLayerLines(listOf(good, TextRun("nan", listOf(rect(0f, Float.NaN, 100f, 30f)))), 1f))
        assertNull(textLayerLines(listOf(good, TextRun("infinite", listOf(rect(0f, 20f, Float.POSITIVE_INFINITY, 30f)))), 1f))
    }

    @Test
    fun rejectsALayerThatDoesNotReadAsText() {
        fun layer(text: String) = listOf(OcrLine(text, Box(0, 0, 100, 10)))
        assertTrue(looksLikeText(layer(receipt)))
        assertFalse(looksLikeText(layer("Summe 12,60")), "too little text")
        assertFalse(looksLikeText(layer("\uFFFD".repeat(10) + receipt)), "replacement characters")
        assertFalse(looksLikeText(layer("\uE000\uE001\uE002 ".repeat(12) + receipt)), "private-use glyphs")
        assertFalse(looksLikeText(emptyList()))
        // Accents, umlauts and symbols are ordinary.
        assertTrue(looksLikeText(layer("Bäckerei Müller Straße 12 – Gesamtbetrag 12,60 € inkl. 7 % MwSt")))
        assertNull(textLayerLines(listOf(TextRun("\uFFFD".repeat(40), listOf(rect(0f, 0f, 100f, 10f)))), 1f))
    }

    /** Every fixture that has enough text reads the same from a text layer as from the OCR lines it is made of. */
    @Test
    fun aTextLayerOfAFixtureReadsAsTheFixtureDoes() {
        val scale = 2f
        var checked = 0
        for (fixture in loadFixtures()) {
            // A skewed receipt has boxes that reach over the page's edge, which the text layer cuts off.
            if (fixture.pages.flatten().any { it.box.left < 0 || it.box.top < 0 }) continue
            val runs = fixture.pages.map { page ->
                page.map { TextRun(it.text, listOf(PageRect(it.box.left / scale, it.box.top / scale, it.box.right / scale, it.box.bottom / scale))) }
            }
            val layers = runs.map { textLayerLines(it, scale) }
            if (layers.any { it == null }) continue
            checked++
            val same = fixture.pages.zip(layers).all { (page, layer) -> page.filter { it.text.isNotBlank() }.map { it.copy(text = it.text.trim(), angle = 0f) } == layer }
            assertTrue(same, "${fixture.name}: the lines changed")
        }
        assertTrue(checked > 20, "Only $checked fixtures have enough text")
    }
}
