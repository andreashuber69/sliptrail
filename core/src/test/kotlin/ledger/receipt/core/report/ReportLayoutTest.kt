package ledger.receipt.core.report

import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import ledger.receipt.core.Share
import ledger.receipt.core.parser.Box
import ledger.receipt.core.parser.OcrLine

/** Every character is as wide as half the font size, so that tests can count on where text breaks. */
private val MEASURER = TextMeasurer { text, style -> text.length * style.size / 2 }

/** A photo of 1000 pixels in height with the given width over height. */
private fun photo(aspect: Float) = PhotoSize((1000 * aspect).roundToInt(), 1000)

/** [count] lines of text that is [height] pixels tall, in the form that the scanner saves. */
private fun printed(count: Int, height: Int) =
    OcrLine.format((0 until count).map { OcrLine("x".repeat(40), Box(100, 100 + it * (height + 5), 900, 100 + it * (height + 5) + height)) })

// An A4 bill photographed in 3000 by 4000 pixels, a till slip in 1200 by 3000, and a slip as narrow as a page is tall.
private val SIZES = mapOf("bill" to PhotoSize(3000, 4000), "slip" to PhotoSize(1200, 3000), "narrow" to PhotoSize(800, 4000))
private val PRINT = mapOf("bill" to printed(80, 40), "slip" to printed(40, 40), "narrow" to printed(40, 30))

/** An expense with the photo of a [kind] of receipt, named after it, and the text that was read from it. */
private fun scanned(id: Int, kind: String, ocr: String? = PRINT.getValue(kind)) =
    expense(id.toLong(), "2026-11-%02d".format(id), 100, photo = "$kind$id", ocr = ocr)

private fun size(path: String) = SIZES.getValue(path.takeWhile { it.isLetter() })

class ReportLayoutTest {
    private val november = ReportPeriod.Month(YearMonth.of(2026, 11))
    private val created = LocalDate.of(2026, 12, 1)

    private fun layout(
        expenses: List<ReportExpense>,
        locale: Locale = Locale.US,
        paper: PaperSize = PaperSize.A4,
        photoSize: ((String) -> PhotoSize?)? = null,
    ): List<ReportPage> = layoutReport(buildReport("Travel", "EUR", november, expenses), locale, paper, created, MEASURER, photoSize)

    private fun List<ReportPage>.texts() = flatMap { page -> page.draws.filterIsInstance<DrawText>() }

    private fun List<ReportPage>.noteLines() = texts().filter { it.x == 158f && it.style == TextStyle.Body }

    private fun many(count: Int) = (1..count).map { expense(it.toLong(), "2026-11-%02d".format(1 + it % 28), 1000L + it, comment = "Lunch $it") }

    @Test
    fun aShortReportIsOnePageWithTitleRowsAndTotal() {
        val pages = layout(
            listOf(
                expense(1, "2026-11-02", 1250, "CHF", "1.0696", time = "12:30", comment = "Lunch"),
                expense(2, "2026-11-03", 2000),
            ),
        )
        assertEquals(1, pages.size)
        val texts = pages.texts().map { it.text }
        for (expected in listOf(
            "Expense report", "Account: Travel (EUR)", "Period: November 2026", "Created: 2026-12-01",
            "2026-11-02 12:30", "Lunch", "12.50 CHF", "1.0696", "13.37 EUR", "20.00 EUR",
            "Total (2 expenses)", "33.37 EUR", "Page 1 of 1", "Travel · November 2026",
        )) {
            assertTrue(expected in texts, "$expected is missing from $texts")
        }
    }

    @Test
    fun aLongReportRepeatsTheHeaderAndNumbersItsPages() {
        for (paper in PaperSize.entries) {
            val pages = layout(many(120), paper = paper)
            assertTrue(pages.size > 2)
            for ((index, page) in pages.withIndex()) {
                val texts = page.draws.filterIsInstance<DrawText>().map { it.text }
                assertTrue("Page ${index + 1} of ${pages.size}" in texts)
                assertTrue("Amount" in texts, "no table header on page ${index + 1} of $paper")
            }
            val numbers = pages.texts().filter { it.x == 40f && it.text.all(Char::isDigit) }.map { it.text.toInt() }
            assertEquals((1..120).toList(), numbers, "$paper")
            assertEquals(1, pages.texts().count { it.text == "Expense report" })
        }
    }

    @Test
    fun nothingLeavesThePageOrCrossesTheMargins() {
        for (paper in PaperSize.entries) {
            val pages = layout(many(120) + expense(500, "2026-11-30", 5, comment = "x ".repeat(300)), paper = paper)
            assertTrue(pages.size > 2)
            for (draw in pages.flatMap { it.draws }) {
                if (draw is DrawText) {
                    assertTrue(draw.baseline in 0f..paper.height, "$paper $draw")
                    val width = MEASURER.width(draw.text, draw.style)
                    val (left, right) = if (draw.rightAligned) draw.x - width to draw.x else draw.x to draw.x + width
                    assertTrue(left >= 40f && right <= paper.width - 40f, "$paper $draw")
                }
            }
        }
    }

    @Test
    fun keepsA4ColumnsWhereTheyWereAndMovesTheRightHandOnesWithLetterMargin() {
        val expenses = listOf(expense(1, "2026-11-02", 1250, "CHF", "1.0696", typed = true))
        for ((paper, right) in mapOf(PaperSize.A4 to 555f, PaperSize.Letter to 572f)) {
            val texts = layout(expenses, paper = paper).texts()
            fun x(text: String) = texts.first { it.text == text }.x
            assertEquals(right, x("In EUR"), "$paper")
            assertEquals(right - 163f, x("12.50 CHF"), "$paper")
            assertEquals(right - 98f, x("1.0696"), "$paper")
            assertEquals(right - 96f, x("*"), "$paper")
            assertEquals(right, x("Page 1 of 1"), "$paper")
            assertEquals(paper.height - 28f, texts.first { it.text == "Page 1 of 1" }.baseline, "$paper")
        }
    }

    @Test
    fun hasNoShareColumnUntilAReceiptIsSplit() {
        val plain = layout(listOf(expense(1, "2026-11-02", 2001), expense(2, "2026-11-03", 1250, "CHF", "1.0696"))).texts().map { it.text }
        assertTrue(plain.none { it == "Share" || it.contains("share") || "/" in it })
    }

    @Test
    fun showsTheShareNextToTheWholeAmountAndTotalsOnlyTheShare() {
        val expenses = listOf(
            expense(1, "2026-11-02", 2001, share = Share.of(1, 2)!!),
            expense(2, "2026-11-03", 1250, "CHF", "1.0696", share = Share.of(1, 3)!!),
            expense(3, "2026-11-04", 500),
        )
        for ((paper, right) in mapOf(PaperSize.A4 to 555f, PaperSize.Letter to 572f)) {
            val texts = layout(expenses, paper = paper).texts()
            val shown = texts.map { it.text }
            for (expected in listOf("Share", "1/2", "1/3", "20.01 EUR", "12.50 CHF", "10.01 EUR", "4.46 EUR", "5.00 EUR", "Total (3 expenses)", "19.47 EUR")) {
                assertTrue(expected in shown, "$paper: $expected is missing from $shown")
            }
            assertEquals(1, texts.count { it.text == "1/2" })
            assertTrue("Amount is the whole receipt; only its share counts in the total." in shown)
            fun x(text: String) = texts.first { it.text == text }.x
            assertEquals(right - 150f, x("Share"), "$paper")
            assertEquals(right - 150f, x("1/2"), "$paper")
            assertEquals(right - 185f, x("Amount"), "$paper")
            assertEquals(right - 185f, x("20.01 EUR"), "$paper")
            assertEquals(right - 98f, x("1.0696"), "$paper")
            assertEquals(right, x("10.01 EUR"), "$paper")
        }
    }

    @Test
    fun keepsAWideShareColumnClearOfTheAmountAndTheNote() {
        val expenses = listOf(expense(1, "2026-11-02", 123_456_789, comment = "x ".repeat(300), share = Share.of(99, 100)!!))
        for (paper in PaperSize.entries) {
            val texts = layout(expenses, paper = paper).texts()
            val right = paper.width - 40f
            val share = texts.first { it.text == "99/100" }
            val amount = texts.first { it.style == TextStyle.Body && it.text.endsWith(" EUR") && it.rightAligned && it.x == right - 185f }
            assertTrue(share.x - MEASURER.width(share.text, share.style) > amount.x, "$paper")
            for (line in texts.filter { it.x == 158f && it.style == TextStyle.Body }) {
                assertTrue(158f + MEASURER.width(line.text, line.style) <= right - 185f - 86f, "$paper $line")
            }
        }
    }

    @Test
    fun namesTheShareInThePhotoCaption() {
        val expenses = listOf(
            expense(1, "2026-11-01", 9000, photo = "photos/1.jpg", share = Share.of(1, 3)!!),
            expense(2, "2026-11-02", 100, photo = "photos/2.jpg"),
        )
        val captions = layout(expenses) { photo(0.5f) }.drop(1).texts().map { it.text }
        assertTrue("#1 · 2026-11-01 · 90.00 EUR · share 1/3" in captions, "$captions")
        assertTrue("#2 · 2026-11-02 · 1.00 EUR" in captions, "$captions")
    }

    @Test
    fun usesLetterWhereLetterIsTheUsualPaper() {
        val letter = listOf(Locale.US, Locale.CANADA, Locale.CANADA_FRENCH) +
            listOf("es-US", "es-MX", "es-CL", "es-CO", "es-VE", "es-GT", "es-CR", "es-PA", "es-SV", "es-NI", "es-PR", "en-PH", "en-BZ")
                .map(Locale::forLanguageTag)
        for (locale in letter) {
            assertEquals(PaperSize.Letter, PaperSize.defaultFor(locale), "$locale")
        }
        for (locale in listOf(Locale.GERMANY, Locale.UK, Locale.FRANCE, Locale.forLanguageTag("de-CH"), Locale.forLanguageTag("es-ES"), Locale.forLanguageTag("es-AR"), Locale.ENGLISH, Locale.ROOT)) {
            assertEquals(PaperSize.A4, PaperSize.defaultFor(locale), "$locale")
        }
    }

    @Test
    fun wrapsALongNoteInsideItsColumnAndShowsTheTail() {
        val pages = layout(listOf(expense(1, "2026-11-02", 100, comment = "Taxi from the airport to the hotel near the central station")))
        val noteLines = pages.noteLines().map { it.text }
        assertTrue(noteLines.size > 1)
        assertEquals("Taxi from the airport to the hotel near the central station", noteLines.joinToString(" "))
        assertTrue(noteLines.all { MEASURER.width(it, TextStyle.Body) <= 148f })
    }

    @Test
    fun cutsAnAbsurdNoteShortSoARowAlwaysFitsAPage() {
        val pages = layout(listOf(expense(1, "2026-11-02", 100, comment = "word ".repeat(2000) + "z".repeat(500))))
        val noteLines = pages.noteLines()
        assertEquals(8, noteLines.size)
        assertTrue(noteLines.last().text.endsWith("…"))
    }

    @Test
    fun breaksAWordThatIsWiderThanTheColumn() {
        val pages = layout(listOf(expense(1, "2026-11-02", 100, comment = "x".repeat(100))))
        val noteLines = pages.noteLines().map { it.text }
        assertTrue(noteLines.size > 1)
        assertEquals("x".repeat(100), noteLines.joinToString(""))
    }

    @Test
    fun marksARatePendingAndSaysItIsNotInTheTotal() {
        val pages = layout(listOf(expense(1, "2026-11-02", 1250, "CHF"), expense(2, "2026-11-03", 2000)))
        val texts = pages.texts().map { it.text }
        assertTrue("rate pending" in texts)
        assertTrue("1 expense without an exchange rate yet is not in the total." in texts)
        assertTrue("Total (1 expense)" in texts)
        assertTrue("20.00 EUR" in texts)
    }

    @Test
    fun marksATypedRateAndExplainsRates() {
        val texts = layout(
            listOf(expense(1, "2026-11-02", 1250, "CHF", "1.07", typed = true), expense(2, "2026-11-03", 1250, "CHF", "1.0696")),
        ).texts()
        assertEquals(1, texts.count { it.text == "*" })
        assertTrue(texts.any { it.text == "* Rate entered by hand." })
        assertTrue(texts.any { it.text.startsWith("Other rates: ECB reference rate") })
    }

    @Test
    fun printsAtMostEightDecimalsOfARate() {
        val texts = layout(listOf(expense(1, "2026-11-02", 100_000, "ISK", "0.0072031234567"))).texts().map { it.text }
        assertTrue("0.00720312" in texts)
    }

    @Test
    fun printsARateAndAmountsWithTheLocalesSeparators() {
        val texts = layout(listOf(expense(1, "2026-11-02", 123_450, "CHF", "1.0696")), Locale.GERMANY).texts().map { it.text }
        assertTrue("1,0696" in texts)
        assertTrue("1.234,50 CHF" in texts)
    }

    @Test
    fun anEmptyPeriodSaysSo() {
        val texts = layout(emptyList()).texts().map { it.text }
        assertTrue("No expenses in this period." in texts)
        assertTrue("Total (0 expenses)" in texts)
    }

    @Test
    fun withoutPhotosNoPageIsAdded() {
        val expenses = listOf(expense(1, "2026-11-02", 100, photo = "photos/a.jpg"))
        val pages = layout(expenses)
        assertEquals(1, pages.size)
        assertTrue(pages.all { page -> page.draws.none { it is DrawPhoto } })
    }

    @Test
    fun appendsTwoPhotosToAPageInReceiptOrder() {
        val expenses = (1..5).map { expense(it.toLong(), "2026-11-0$it", 100, photo = "photos/$it.jpg") } + expense(9, "2026-11-09", 100)
        val pages = layout(expenses) { photo(0.5f) }
        assertEquals(1 + 3, pages.size)
        val photos = pages.drop(1).map { page -> page.draws.filterIsInstance<DrawPhoto>() }
        assertEquals(listOf(2, 2, 1), photos.map { it.size })
        assertEquals((1..5).map { "photos/$it.jpg" }, photos.flatten().map { it.path })
        assertTrue("#3 · 2026-11-03 · 1.00 EUR" in pages[2].draws.filterIsInstance<DrawText>().map { it.text })
        assertTrue("Page 4 of 4" in pages.last().draws.filterIsInstance<DrawText>().map { it.text })
    }

    @Test
    fun fitsEachPhotoIntoItsHalfOfThePageWithoutDistortion() {
        val expenses = listOf(
            expense(1, "2026-11-01", 100, photo = "tall"),
            expense(2, "2026-11-02", 100, photo = "wide"),
            expense(3, "2026-11-03", 100, photo = "huge"),
        )
        val aspects = mapOf("tall" to 0.2f, "wide" to 1.5f, "huge" to 0.7f)
        for (paper in PaperSize.entries) {
            val pages = layout(expenses, paper = paper) { photo(aspects.getValue(it)) }
            val photos = pages.drop(1).flatMap { page -> page.draws.filterIsInstance<DrawPhoto>() }.associateBy { it.path }
            for ((path, photo) in photos) {
                assertEquals(aspects.getValue(path), photo.width / photo.height, 0.001f, path)
                assertTrue(photo.left >= 40f && photo.left + photo.width <= paper.width - 40f + 0.01f, "$paper $path")
                assertTrue(photo.top >= 0f && photo.top + photo.height <= paper.height - 52f + 0.01f, "$paper $path")
            }
            // Side by side on one page: the first starts at the left margin, the second right of the first's half.
            assertEquals(40f, photos.getValue("tall").left)
            assertTrue(photos.getValue("wide").left > paper.width / 2 - 40f)
            assertEquals((paper.width - 80f - 16f) / 2, photos.getValue("wide").width, 0.01f)
        }
    }

    @Test
    fun saysWhenAPhotoCannotBeRead() {
        val pages = layout(listOf(expense(1, "2026-11-02", 100, photo = "photos/gone.jpg"))) { null }
        assertEquals(2, pages.size)
        assertTrue("Photo unavailable" in pages.drop(1).texts().map { it.text })
        assertTrue(pages[1].draws.none { it is DrawPhoto })
    }

    private fun List<ReportPage>.photos() = drop(1).map { page -> page.draws.filterIsInstance<DrawPhoto>() }

    @Test
    fun givesAReceiptWithSmallTextAPageOfItsOwnAndPairsTheOthersInOrder() {
        for (paper in PaperSize.entries) {
            val pages = layout(listOf(scanned(1, "slip"), scanned(2, "bill"), scanned(3, "slip"), scanned(4, "slip")), paper = paper, photoSize = ::size)
            val photos = pages.photos()
            assertEquals(listOf(listOf("slip1"), listOf("bill2"), listOf("slip3", "slip4")), photos.map { page -> page.map { it.path } }, "$paper")
            assertEquals(listOf(listOf(false), listOf(true), listOf(false, false)), photos.map { page -> page.map { it.fullPage } }, "$paper")
            assertTrue("#2 · 2026-11-02 · 1.00 EUR" in pages[2].draws.filterIsInstance<DrawText>().map { it.text })
            assertTrue("Page 4 of 4" in pages.last().draws.filterIsInstance<DrawText>().map { it.text })
        }
    }

    @Test
    fun fillsThePageWithAFullPagePhotoWithoutDistortion() {
        for (paper in PaperSize.entries) {
            val photo = layout(listOf(scanned(1, "bill")), paper = paper, photoSize = ::size).photos().single().single()
            assertEquals(0.75f, photo.width / photo.height, 0.001f)
            assertTrue(photo.left == 40f && photo.top + photo.height <= paper.height - 52f + 0.01f, "$paper")
        }
    }

    @Test
    fun fitsAFullPagePhotoToTheWidthOfA4AndTheHeightOfLetter() {
        val a4 = layout(listOf(scanned(1, "bill")), paper = PaperSize.A4, photoSize = ::size).photos().single().single()
        assertEquals(PaperSize.A4.width - 80f, a4.width, 0.01f)
        val letter = layout(listOf(scanned(1, "bill")), paper = PaperSize.Letter, photoSize = ::size).photos().single().single()
        assertEquals(PaperSize.Letter.height - 52f, letter.top + letter.height, 0.01f)
        assertTrue(letter.width < PaperSize.Letter.width - 80f)
    }

    @Test
    fun keepsPairingReceiptsWhoseTextIsBigEnough() {
        for (paper in PaperSize.entries) {
            val pages = layout((1..4).map { scanned(it, "slip") }, paper = paper, photoSize = ::size)
            assertEquals(listOf(2, 2), pages.photos().map { it.size }, "$paper")
            assertTrue(pages.photos().flatten().none { it.fullPage })
        }
    }

    @Test
    fun keepsTwoToAPageWithoutReadableLinesOfText() {
        for (ocr in listOf(null, "", "not an OCR line")) {
            val pages = layout(listOf(scanned(1, "bill", ocr), scanned(2, "bill", ocr)), photoSize = ::size)
            assertEquals(listOf(2), pages.photos().map { it.size }, "$ocr")
            assertTrue(pages.photos().flatten().none { it.fullPage })
        }
    }

    @Test
    fun keepsAReceiptInItsHalfIfAPageWouldNotMakeItLarger() {
        for (paper in PaperSize.entries) {
            val pages = layout(listOf(scanned(1, "narrow"), scanned(2, "narrow")), paper = paper, photoSize = ::size)
            assertEquals(listOf(2), pages.photos().map { it.size }, "$paper")
        }
    }

    @Test
    fun keepsAnUnreadablePhotoInItsHalf() {
        val pages = layout(listOf(scanned(1, "bill"), scanned(2, "bill")), photoSize = { null })
        assertEquals(2, pages.size)
        assertEquals(2, pages[1].draws.filterIsInstance<DrawText>().count { it.text == "Photo unavailable" })
    }
}
