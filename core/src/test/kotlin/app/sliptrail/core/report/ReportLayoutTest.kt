package app.sliptrail.core.report

import app.sliptrail.core.Share
import app.sliptrail.core.parser.Box
import app.sliptrail.core.parser.OcrLine
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Every character is as wide as half the font size, so that tests can count on where text breaks. */
private val MEASURER = TextMeasurer { text, style -> text.length * style.size / 2 }

/** The locale of a German report for someone in Germany. */
private val GERMAN_LOCALE = reportLocale("de", Locale.GERMANY)

/** The margins that most of these tests lay out with: 40 pt at the sides, 50 pt at the top and bottom. */
private val MARGINS = Margins(40f, 50f)

/** A photo of 1000 pixels in height with the given width over height. */
private fun photo(aspect: Float) = PhotoSize((1000 * aspect).roundToInt(), 1000)

/** [count] lines of text that is [height] pixels tall, in the form that the scanner saves. */
private fun printed(count: Int, height: Int) =
    OcrLine.format((0 until count).map { OcrLine("x".repeat(40), Box(100, 100 + it * (height + 5), 900, 100 + it * (height + 5) + height)) })

// An A4 bill photographed in 3000 by 4000 pixels, a register slip in 1200 by 3000, and a slip as narrow as a page is tall.
private val SIZES = mapOf("bill" to PhotoSize(3000, 4000), "slip" to PhotoSize(1200, 3000), "narrow" to PhotoSize(800, 4000))
private val PRINT = mapOf("bill" to printed(80, 40), "slip" to printed(40, 40), "narrow" to printed(40, 30))

/** An expense with the photo of a [kind] of receipt, named after it, and the text that was read from it. */
private fun scanned(id: Int, kind: String, ocr: String? = PRINT.getValue(kind), comment: String = "") =
    expense(id.toLong(), "2026-11-%02d".format(id), 100, comment = comment, photo = "$kind$id", ocr = ocr)

private fun size(path: String) = SIZES.getValue(path.takeWhile { it.isLetter() })

class ReportLayoutTest {
    private val november = ReportPeriod.Month(YearMonth.of(2026, 11))
    private val created = LocalDate.of(2026, 12, 1)

    private fun layout(
        expenses: List<ReportExpense>,
        locale: Locale = Locale.US,
        paper: PaperSize = PaperSize.A4,
        margins: Margins = MARGINS,
        tag: String? = null,
        words: ReportTexts = EnglishReportTexts,
        owedTo: Creditor? = null,
        photoSize: ((String) -> PhotoSize?)? = null,
    ): List<ReportPage> = layoutReport(buildReport("Travel", "EUR", november, expenses, tag, owedTo), locale, paper, margins, created, MEASURER, photoSize, words)

    private fun List<ReportPage>.texts() = flatMap { page -> page.draws.filterIsInstance<DrawText>() }

    private fun List<ReportPage>.noteLines() = texts().filter { it.x == 138f && it.style == TextStyle.Body }

    private fun many(count: Int) = (1..count).map { expense(it.toLong(), "2026-11-%02d".format(1 + it % 28), 1000L + it, comment = "Lunch $it") }

    @Test
    fun theWordsComeFromTheTextsThatAreGiven() {
        val german = object : ReportTexts by EnglishReportTexts {
            override val title = "Spesenbericht"
            override val noExpenses = "Keine Ausgaben in diesem Zeitraum."
            override fun total(count: Int) = "Summe ($count)"
            override fun pageOf(page: Int, pages: Int) = "Seite $page von $pages"
        }

        val texts = layout(emptyList(), words = german).texts().map { it.text }

        for (expected in listOf("Spesenbericht", "Keine Ausgaben in diesem Zeitraum.", "Summe (0)", "Seite 1 von 1")) {
            assertTrue(expected in texts, "$expected is missing from $texts")
        }
        assertFalse("Expense report" in texts || "Page 1 of 1" in texts, "$texts")
    }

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
    fun keepsTheRightHandColumnsAtTheirDistanceFromTheMarginOnEachPaper() {
        val expenses = listOf(expense(1, "2026-11-02", 1250, "CHF", "1.0696", typed = true))
        for ((paper, right) in mapOf(PaperSize.A4 to 555f, PaperSize.Letter to 572f)) {
            val texts = layout(expenses, paper = paper).texts()
            fun x(text: String) = texts.first { it.text == text }.x
            assertEquals(right, x("In EUR"), "$paper")
            assertEquals(right - 126f, x("12.50 CHF"), "$paper")
            assertEquals(right - 80f, x("1.0696"), "$paper")
            assertEquals(right - 78f, x("*"), "$paper")
            assertEquals(right, x("Page 1 of 1"), "$paper")
            assertEquals(paper.height - 25f, texts.first { it.text == "Page 1 of 1" }.baseline, "$paper")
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
            assertEquals(right - 126f, x("Share"), "$paper")
            assertEquals(right - 126f, x("1/2"), "$paper")
            assertEquals(right - 160f, x("Amount"), "$paper")
            assertEquals(right - 160f, x("20.01 EUR"), "$paper")
            assertEquals(right - 80f, x("1.0696"), "$paper")
            assertEquals(right, x("10.01 EUR"), "$paper")
        }
    }

    @Test
    fun keepsAWideShareColumnClearOfTheAmountAndTheNote() {
        val expenses = listOf(expense(1, "2026-11-02", 12_345_678, comment = "x ".repeat(300), share = Share.of(99, 100)!!))
        for (paper in PaperSize.entries) {
            val texts = layout(expenses, paper = paper).texts()
            val right = paper.width - 40f
            val share = texts.first { it.text == "99/100" }
            val amount = texts.first { it.style == TextStyle.Body && it.text.endsWith(" EUR") && it.rightAligned && it.x == right - 160f }
            assertTrue(share.x - MEASURER.width(share.text, share.style) > amount.x, "$paper")
            for (line in texts.filter { it.x == 138f && it.style == TextStyle.Body }) {
                assertTrue(138f + MEASURER.width(line.text, line.style) <= right - 160f - 72f, "$paper $line")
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
        assertTrue(noteLines.all { MEASURER.width(it, TextStyle.Body) <= 595f - 40f - 126f - 72f - 138f })
    }

    @Test
    fun cutsAnAbsurdNoteShortSoARowAlwaysFitsAPage() {
        val pages = layout(listOf(expense(1, "2026-11-02", 100, comment = "word ".repeat(2000) + "z".repeat(500))))
        val noteLines = pages.noteLines()
        assertEquals(6, noteLines.size)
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
                assertTrue(photo.top >= 0f && photo.top + photo.height <= paper.height - 50f + 0.01f, "$paper $path")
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
            assertTrue(photo.left == 40f && photo.top + photo.height <= paper.height - 50f + 0.01f, "$paper")
        }
    }

    @Test
    fun fitsAFullPagePhotoToTheWidthOfA4AndTheHeightOfLetter() {
        val a4 = layout(listOf(scanned(1, "bill")), paper = PaperSize.A4, photoSize = ::size).photos().single().single()
        assertEquals(PaperSize.A4.width - 80f, a4.width, 0.01f)
        val letter = layout(listOf(scanned(1, "bill")), paper = PaperSize.Letter, photoSize = ::size).photos().single().single()
        assertEquals(PaperSize.Letter.height - 50f, letter.top + letter.height, 0.01f)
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

    // The photo's box starts at 64 pt, a page's text area ends 52 pt above its bottom, and a comment line takes 10.5 pt after a 4 pt gap.
    private fun room(paper: PaperSize, commentLines: Int) = paper.height - 50f - 66f - if (commentLines == 0) 0f else 4f + 10.5f * commentLines

    /** The comment lines of the photos on [this] page: small type between the caption and the footer. */
    private fun ReportPage.comments(paper: PaperSize) =
        draws.filterIsInstance<DrawText>().filter { it.style == TextStyle.Small && it.baseline > 66f && it.baseline < paper.height - 40f }

    private fun ReportPage.photos() = draws.filterIsInstance<DrawPhoto>()

    @Test
    fun putsTheCommentBelowThePhotoAndLeavesItOutOfTheCaption() {
        for (paper in PaperSize.entries) {
            val page = layout(listOf(expense(1, "2026-11-01", 100, comment = "Dinner with\nthe client", photo = "p")), paper = paper) { photo(0.5f) }.last()
            val photo = page.photos().single()
            assertTrue("#1 · 2026-11-01 · 1.00 EUR" in listOf(page).texts().map { it.text }, "$paper")
            val comment = page.comments(paper).single()
            assertEquals("Dinner with the client", comment.text, "$paper")
            assertEquals(photo.left, comment.x, "$paper")
            assertEquals(photo.top + photo.height + 4f + 8f, comment.baseline, 0.01f, "$paper")
            assertEquals(66f, photo.top, "$paper")
            assertEquals((paper.width - 96f) / 2, photo.width, 0.01f, "$paper")
        }
    }

    @Test
    fun wrapsALongPhotoCommentToThreeLinesAndCutsTheRestWithAnEllipsis() {
        for (paper in PaperSize.entries) {
            val comment = ("word ".repeat(100) + "x".repeat(300)).trim()
            val page = layout(listOf(expense(1, "2026-11-01", 100, comment = comment, photo = "p")), paper = paper) { photo(0.5f) }.last()
            val lines = page.comments(paper)
            assertEquals(3, lines.size, "$paper")
            assertTrue(lines.last().text.endsWith("…"), "$paper")
            assertTrue(lines.all { it.x == 40f && MEASURER.width(it.text, it.style) <= (paper.width - 96f) / 2 }, "$paper")
            assertEquals(listOf(10.5f, 10.5f), lines.zipWithNext { a, b -> b.baseline - a.baseline }, "$paper")
        }
    }

    @Test
    fun showsAShortCommentInFullAndAnEmptyOneNotAtAll() {
        val expenses = listOf(expense(1, "2026-11-01", 100, comment = "Taxi", photo = "a"), expense(2, "2026-11-02", 100, comment = "  ", photo = "b"))
        val page = layout(expenses) { photo(0.5f) }.last()
        assertEquals(listOf("Taxi"), page.comments(PaperSize.A4).map { it.text })
    }

    @Test
    fun scalesATallPhotoDownBySomeLinesOfCommentAndNotForNone() {
        for (paper in PaperSize.entries) {
            for ((comment, lines) in listOf("" to 0, "Taxi" to 1, "word ".repeat(30) to 3, "word ".repeat(400) to 3)) {
                val page = layout(listOf(expense(1, "2026-11-01", 100, comment = comment, photo = "p")), paper = paper) { photo(0.2f) }.last()
                val photo = page.photos().single()
                assertEquals(66f, photo.top, "$paper $lines")
                assertEquals(room(paper, lines), photo.height, 0.01f, "$paper $lines")
                assertEquals(0.2f, photo.width / photo.height, 0.001f, "$paper $lines")
                val shown = page.comments(paper)
                assertEquals(lines, shown.size, "$paper $lines")
                // The text, descenders and all, stays above the bottom margin.
                if (shown.isNotEmpty()) {
                    assertTrue(shown.first().baseline > photo.top + photo.height, "$paper")
                    assertTrue(shown.last().baseline + 2f <= paper.height - 50f + 0.01f, "$paper $lines")
                }
            }
        }
    }

    @Test
    fun keepsThePhotosTopsAlignedWhenOnlyOneHasAComment() {
        for (paper in PaperSize.entries) {
            val expenses = listOf(expense(1, "2026-11-01", 100, comment = "word ".repeat(30), photo = "a"), expense(2, "2026-11-02", 100, photo = "b"))
            val photos = layout(expenses, paper = paper) { photo(0.2f) }.last().photos()
            assertEquals(listOf(66f, 66f), photos.map { it.top }, "$paper")
            assertEquals(listOf(room(paper, 3), room(paper, 0)), photos.map { it.height }, "$paper")
        }
    }

    @Test
    fun keepsAPhotoWithRoomBelowItAtItsFullWidth() {
        for (paper in PaperSize.entries) {
            val photo = layout(listOf(expense(1, "2026-11-01", 100, comment = "word ".repeat(100), photo = "p")), paper = paper) { photo(1.5f) }.last().photos().single()
            assertEquals((paper.width - 96f) / 2, photo.width, 0.01f, "$paper")
            assertTrue(photo.height < room(paper, 3) / 2, "$paper")
        }
    }

    @Test
    fun laysTheCommentOfEachPhotoUnderItOnItsOwn() {
        val expenses = listOf(expense(1, "2026-11-01", 100, comment = "First", photo = "a"), expense(2, "2026-11-02", 100, comment = "Second", photo = "b"))
        val page = layout(expenses) { photo(0.5f) }.last()
        val photos = page.photos()
        val comments = page.comments(PaperSize.A4)
        assertEquals(listOf("First", "Second"), comments.map { it.text })
        assertEquals(photos.map { it.left }, comments.map { it.x })
    }

    @Test
    fun showsTheCommentUnderAPhotoThatCannotBeRead() {
        val page = layout(listOf(expense(1, "2026-11-01", 100, comment = "Taxi", photo = "gone"))) { null }.last()
        val texts = page.draws.filterIsInstance<DrawText>()
        val unavailable = texts.first { it.text == "Photo unavailable" }
        val comment = page.comments(PaperSize.A4).single()
        assertEquals("Taxi", comment.text)
        assertTrue(comment.baseline > unavailable.baseline)
    }

    @Test
    fun wrapsTheCommentOfAFullPageReceiptToTheWholePageWidth() {
        for (paper in PaperSize.entries) {
            val comment = "word ".repeat(18).trim()
            val page = layout(listOf(scanned(1, "bill", comment = comment)), paper = paper, photoSize = ::size).last()
            val photo = page.photos().single()
            assertTrue(photo.fullPage, "$paper")
            val lines = page.comments(paper)
            assertEquals(1, lines.size, "$paper")
            assertEquals(comment, lines.single().text, "$paper")
            assertTrue(lines.single().baseline > photo.top + photo.height, "$paper")
            assertTrue(lines.single().baseline + 2f <= paper.height - 50f + 0.01f, "$paper")
        }
    }

    @Test
    fun keepsAFullPageReceiptOnItsPageAndMakesRoomForALongCommentOnLetter() {
        for (paper in PaperSize.entries) {
            val page = layout(listOf(scanned(1, "bill", comment = "word ".repeat(400))), paper = paper, photoSize = ::size).last()
            val photo = page.photos().single()
            assertTrue(photo.fullPage, "$paper")
            assertEquals(0.75f, photo.width / photo.height, 0.001f, "$paper")
            assertTrue(photo.width <= paper.width - 80f + 0.01f && photo.height <= room(paper, 3) + 0.01f, "$paper")
            val lines = page.comments(paper)
            assertEquals(3, lines.size, "$paper")
            assertTrue(lines.last().baseline + 2f <= paper.height - 50f + 0.01f, "$paper")
        }
    }

    @Test
    fun stillPairsReceiptsWhoseTextIsBigEnoughWhateverTheirComment() {
        for (paper in PaperSize.entries) {
            val slips = (1..4).map { scanned(it, "slip", comment = "word ".repeat(30)) } + (5..6).map { scanned(it, "narrow", comment = "Taxi") }
            val pages = layout(slips, paper = paper, photoSize = ::size).drop(1)
            assertEquals(listOf(2, 2, 2), pages.map { it.photos().size }, "$paper")
            assertTrue(pages.flatMap { it.photos() }.none { it.fullPage }, "$paper")
            assertEquals(listOf(6, 6, 2), pages.map { it.comments(paper).size }, "$paper")
        }
    }

    @Test
    fun keepsTheTextOfEveryPhotoCommentInsideTheMargins() {
        for (paper in PaperSize.entries) {
            val expenses = (1..6).map { expense(it.toLong(), "2026-11-0$it", 100, comment = "x".repeat(40 * it), photo = "p$it") }
            val pages = layout(expenses, paper = paper) { photo(0.3f) }
            for (draw in pages.drop(1).flatMap { it.draws }) {
                if (draw is DrawText) {
                    val width = MEASURER.width(draw.text, draw.style)
                    val (left, right) = if (draw.rightAligned) draw.x - width to draw.x else draw.x to draw.x + width
                    assertTrue(left >= 40f && right <= paper.width - 40f && draw.baseline <= paper.height, "$paper $draw")
                }
            }
        }
    }

    private val longComment = "Dinner with the client at the hotel, then a taxi back to the office for the late call"

    @Test
    fun cutsATableCommentToOneLineWhenItsPhotoIsInTheReport() {
        for (paper in PaperSize.entries) {
            val pages = layout(listOf(expense(1, "2026-11-01", 100, comment = longComment, photo = "p")), paper = paper) { photo(0.5f) }
            val note = pages.first().draws.filterIsInstance<DrawText>().filter { it.x == 138f && it.style == TextStyle.Body }
            assertEquals(1, note.size, "$paper")
            assertTrue(note.single().text.endsWith("…") && longComment.startsWith(note.single().text.dropLast(1)), "$paper ${note.single().text}")
            assertTrue(MEASURER.width(note.single().text, TextStyle.Body) <= paper.width - 40f - 126f - 72f - 138f, "$paper")
            // The photo page has the comment in lines of its own.
            assertEquals(longComment, pages.last().comments(paper).joinToString(" ") { it.text }, "$paper")
        }
    }

    @Test
    fun keepsAShortTableCommentAsItIsAndJoinsItsLines() {
        val expenses = listOf(expense(1, "2026-11-01", 100, comment = "Taxi", photo = "a"), expense(2, "2026-11-02", 100, comment = "Dinner\nwith client", photo = "b"))
        val note = layout(expenses) { photo(0.5f) }.first().draws.filterIsInstance<DrawText>().filter { it.x == 138f && it.style == TextStyle.Body }
        assertEquals(listOf("Taxi", "Dinner with client"), note.map { it.text })
    }

    @Test
    fun keepsWrappingATableCommentThatHasNoPhotoToShowIt() {
        // An expense without a photo, a report without photos, and a photo that can't be read all keep the wrapped note.
        val withoutPhoto = layout(listOf(expense(1, "2026-11-01", 100, comment = longComment)), photoSize = { photo(0.5f) })
        val withoutPhotos = layout(listOf(expense(1, "2026-11-01", 100, comment = longComment, photo = "p")))
        for (pages in listOf(withoutPhoto, withoutPhotos)) {
            assertEquals(longComment, pages.noteLines().joinToString(" ") { it.text })
            assertTrue(pages.noteLines().size > 1)
        }
    }

    @Test
    fun cutsTheTableCommentEvenIfThePhotoCannotBeReadAsItsPageStillHasTheComment() {
        val pages = layout(listOf(expense(1, "2026-11-01", 100, comment = longComment, photo = "gone"))) { null }
        assertEquals(1, pages.noteLines().size)
        assertEquals(longComment, pages.last().comments(PaperSize.A4).joinToString(" ") { it.text })
    }

    @Test
    fun fitsMoreRowsOnATablePageWithOneLineComments() {
        fun expenses(photo: Boolean) =
            (1..60).map { expense(it.toLong(), "2026-11-%02d".format(1 + it % 28), 100, comment = longComment, photo = if (photo) "p$it" else null) }
        val withPhotos = layout(expenses(photo = true)) { photo(0.5f) }
        val tablePages = withPhotos.indexOfFirst { it.photos().isNotEmpty() }
        assertTrue(tablePages > 0 && tablePages < layout(expenses(photo = false)).size)
        assertEquals(60, withPhotos.take(tablePages).flatMap { it.draws }.count { it is DrawText && it.x == 138f && it.style == TextStyle.Body })
    }

    private fun marginsToTry(paper: PaperSize): List<Margins> {
        val choices = paper.marginChoices
        return listOf(Margins(choices.first(), choices.last()), Margins(choices.last(), choices.first()), Margins(paper.defaultMargin, paper.defaultMargin))
    }

    @Test
    fun keepsEverythingInsideTheChosenMargins() {
        for (paper in PaperSize.entries) {
            for (margins in marginsToTry(paper)) {
                val h = margins.horizontal
                val v = margins.vertical
                val pages = layout(many(60) + expense(500, "2026-11-30", 5, comment = "x ".repeat(300), photo = "p"), paper = paper, margins = margins) { photo(0.5f) }
                assertTrue(pages.size > 2)
                for (draw in pages.flatMap { it.draws }) {
                    when (draw) {
                        is DrawText -> {
                            val width = MEASURER.width(draw.text, draw.style)
                            val (left, right) = if (draw.rightAligned) draw.x - width to draw.x else draw.x to draw.x + width
                            assertTrue(left >= h - 0.01f && right <= paper.width - h + 0.01f, "$paper $margins $draw")
                            assertTrue(draw.baseline >= v && draw.baseline < paper.height, "$paper $margins $draw")
                        }
                        is DrawPhoto -> assertTrue(
                            draw.left >= h - 0.01f && draw.left + draw.width <= paper.width - h + 0.01f &&
                                draw.top >= v && draw.top + draw.height <= paper.height - v + 0.01f,
                            "$paper $margins $draw",
                        )
                        is DrawRule -> assertTrue(draw.left == h && draw.right == paper.width - h && draw.y in v..paper.height - v, "$paper $margins $draw")
                    }
                }
            }
        }
    }

    @Test
    fun theGermanHeadingsStayApartAndInsideTheMarginsOnEachPaper() {
        val expenses = listOf(
            expense(1, "2026-11-02", 2001, share = Share.of(1, 2)!!),
            expense(2, "2026-11-03", 1250, "CHF", "1.0696"),
            expense(3, "2026-11-04", 500, "CHF"),
        )
        val headings = setOf("#", "Datum", "Notiz", "Betrag", "Anteil", "Kurs", "In EUR")
        for (paper in PaperSize.entries) {
            for (margins in marginsToTry(paper)) {
                val row = layout(expenses, GERMAN_LOCALE, paper, margins, words = GermanReportTexts).texts().filter { it.style == TextStyle.Bold && it.text in headings }
                assertEquals(headings, row.map { it.text }.toSet(), "$paper $margins")
                val spans = row.map { if (it.rightAligned) it.x - MEASURER.width(it.text, it.style) to it.x else it.x to it.x + MEASURER.width(it.text, it.style) }.sortedBy { it.first }
                assertTrue(spans.first().first >= margins.horizontal && spans.last().second <= paper.width - margins.horizontal, "$paper $margins $spans")
                for ((before, after) in spans.zipWithNext()) assertTrue(before.second <= after.first, "$paper $margins $spans")
            }
        }
    }

    @Test
    fun theGermanNotesUnderTheTotalTakeNoMoreThanTwoLinesEach() {
        val notes = mapOf(
            GermanReportTexts.pendingNote(1) to expense(1, "2026-11-02", 1250, "CHF"),
            GermanReportTexts.shareNote to expense(1, "2026-11-02", 1250, share = Share.of(1, 2)!!),
            GermanReportTexts.typedRateNote to expense(1, "2026-11-02", 1250, "CHF", "1.07", typed = true),
            GermanReportTexts.ecbRateNote to expense(1, "2026-11-02", 1250, "CHF", "1.0696"),
        )
        for (paper in PaperSize.entries) {
            for (margins in marginsToTry(paper)) {
                for ((note, expense) in notes) {
                    val lines = layout(listOf(expense), GERMAN_LOCALE, paper, margins, words = GermanReportTexts).texts()
                        .filter { it.style == TextStyle.Small && !it.rightAligned && it.x == margins.horizontal && it.baseline < paper.height - margins.vertical }
                    assertTrue(lines.size in 1..2, "$paper $margins ${lines.size} lines of $note")
                    assertEquals(note, lines.joinToString(" ") { it.text }, "$paper $margins")
                }
            }
        }
    }

    @Test
    fun putsTheFooterInTheMiddleOfTheBottomMarginAndNothingElseBelowItsTop() {
        for (paper in PaperSize.entries) {
            for (margins in marginsToTry(paper)) {
                val v = margins.vertical
                for (page in layout(many(60), paper = paper, margins = margins)) {
                    val (footer, body) = page.draws.filterIsInstance<DrawText>().partition { it.baseline > paper.height - v }
                    assertEquals(2, footer.size, "$paper $margins")
                    assertTrue(footer.all { it.baseline == paper.height - v / 2 && it.style == TextStyle.Small }, "$paper $margins")
                    assertEquals(margins.horizontal, footer.first { !it.rightAligned }.x, "$paper $margins")
                    assertEquals(paper.width - margins.horizontal, footer.first { it.rightAligned }.x, "$paper $margins")
                    assertTrue(body.all { it.baseline <= paper.height - v }, "$paper $margins")
                }
            }
        }
    }

    @Test
    fun movesTheColumnsWithTheHorizontalMarginAndTheFirstLineWithTheVerticalOne() {
        val expenses = listOf(expense(1, "2026-11-02", 1250, "CHF", "1.0696", comment = "Lunch"))
        for (paper in PaperSize.entries) {
            val margins = Margins(paper.marginChoices.first(), paper.marginChoices.last())
            val texts = layout(expenses, paper = paper, margins = margins).texts()
            fun first(text: String) = texts.first { it.text == text }
            assertEquals(margins.horizontal, first("#").x, "$paper")
            assertEquals(margins.horizontal + 20f, first("Date").x, "$paper")
            assertEquals(margins.horizontal + 98f, first("Lunch").x, "$paper")
            assertEquals(paper.width - margins.horizontal, first("In EUR").x, "$paper")
            assertEquals(margins.vertical + 16f, first("Expense report").baseline, "$paper")
        }
    }

    @Test
    fun leavesTheNoteColumnRoomAtTheWidestMargins() {
        val shared = expense(1, "2026-11-02", 1250, share = Share.of(1, 2)!!)
        for (paper in PaperSize.entries) {
            val margins = Margins(paper.marginChoices.last(), paper.defaultMargin)
            for (expenses in listOf(listOf(expense(1, "2026-11-02", 1250)), listOf(shared))) {
                val texts = layout(expenses, paper = paper, margins = margins).texts()
                val note = texts.first { it.text == "Note" }.x
                val amount = texts.first { it.text == "Amount" }.x
                assertTrue(amount - 72f - note >= 30f, "$paper ${amount - 72f - note}")
            }
        }
    }

    @Test
    fun givesTheNoteColumnRoomAtTheUsualMargins() {
        for (paper in PaperSize.entries) {
            val margins = Margins(paper.defaultMargin, paper.defaultMargin)
            val texts = layout(listOf(expense(1, "2026-11-02", 1250)), paper = paper, margins = margins).texts()
            val note = texts.first { it.text == "Note" }.x
            val amount = texts.first { it.text == "Amount" }.x
            assertTrue(amount - 72f - note >= 150f, "$paper ${amount - 72f - note}")
        }
    }

    @Test
    fun givesEachPaperItsUsualMarginAmongItsChoices() {
        assertEquals(72f, PaperSize.Letter.defaultMargin)
        assertEquals(70.87f, PaperSize.A4.defaultMargin, 0.01f)
        for (paper in PaperSize.entries) {
            assertTrue(paper.defaultMargin in paper.marginChoices, "$paper")
            assertEquals(paper.marginChoices.sorted(), paper.marginChoices, "$paper")
        }
    }

    @Test
    fun writesAMarginInThePapersUnit() {
        val a4 = PaperSize.A4.marginChoices.map { PaperSize.A4.marginText(it, Locale.US) }
        assertEquals(listOf("10 mm", "15 mm", "20 mm", "25 mm", "30 mm"), a4)
        val letter = PaperSize.Letter.marginChoices.map { PaperSize.Letter.marginText(it, Locale.US) }
        assertEquals(listOf("0.5 in", "0.75 in", "1 in", "1.25 in"), letter)
        // A margin chosen for the other paper keeps its size.
        assertEquals("25.4 mm", PaperSize.A4.marginText(72f, Locale.US))
        assertEquals("0.98 in", PaperSize.Letter.marginText(PaperSize.A4.defaultMargin, Locale.US))
        assertEquals("0,75 in", PaperSize.Letter.marginText(54f, Locale.GERMANY))
    }

    @Test
    fun aReportWithoutMerchantCategoryOrTagHasNoneOfTheNewLines() {
        val texts = layout(listOf(expense(1, "2026-11-02", 1250, comment = "Lunch"), expense(2, "2026-11-03", 2000))).texts()
        assertEquals(listOf("Lunch"), texts.filter { it.x == 138f && it.text != "Note" }.map { it.text })
        assertEquals(
            listOf("Account: Travel (EUR)", "Period: November 2026", "Created: 2026-12-01"),
            texts.filter { it.x == 40f && it.style == TextStyle.Body && it.text.contains(": ") }.map { it.text },
        )
        assertTrue(texts.none { it.text == "By category" || it.text == "No category" || it.text.startsWith("Tag") })
    }

    @Test
    fun putsTheMerchantAboveTheCommentAndTheTagsBelowItInTheNoteColumn() {
        val pages = layout(listOf(expense(1, "2026-11-02", 1250, comment = "Lunch", merchant = "Chez Test", tags = listOf("trip", "work"))))
        val note = pages.texts().filter { it.x == 138f && it.text != "Note" }
        assertEquals(listOf("Chez Test", "Lunch", "trip, work"), note.map { it.text })
        assertEquals(listOf(TextStyle.Bold, TextStyle.Body, TextStyle.Italic), note.map { it.style })
        assertEquals(listOf(11.5f, 11.5f), note.zipWithNext { a, b -> b.baseline - a.baseline })
        assertEquals(note[0].baseline, pages.texts().first { it.text == "12.50 EUR" }.baseline)
    }

    @Test
    fun theLabelsLeaveTheCommentTheLinesThatAreLeftAndCutLongOnesShort() {
        val comment = "word ".repeat(200)
        val all = layout(listOf(expense(1, "2026-11-02", 100, comment = comment, merchant = "m ".repeat(100), tags = listOf("t".repeat(300))))).texts()
        assertEquals(listOf(TextStyle.Bold, TextStyle.Body, TextStyle.Body, TextStyle.Body, TextStyle.Body, TextStyle.Italic), all.filter { it.x == 138f && it.text != "Note" }.map { it.style })
        assertTrue(all.first { it.style == TextStyle.Bold && it.text.startsWith("m ") }.text.endsWith("…"))
        assertTrue(all.first { it.style == TextStyle.Italic }.text.endsWith("…"))
    }

    @Test
    fun withAPhotoTheTableShowsTheMerchantOneLineOfTheCommentAndTheTags() {
        val expenses = listOf(expense(1, "2026-11-02", 100, comment = "a\nb ".repeat(50), photo = "slip1", merchant = "Chez Test", tags = listOf("trip")))
        val note = layout(expenses, photoSize = ::size).texts().filter { it.x == 138f && it.text != "Note" }
        assertEquals(3, note.size)
        assertEquals(listOf("Chez Test", "trip"), note.filter { it.style != TextStyle.Body }.map { it.text })
    }

    @Test
    fun printsTheCategoryTotalsAfterTheTotalWhichAddUpToIt() {
        val pages = layout(
            listOf(
                expense(1, "2026-11-02", 1250, "CHF", "1.0696", category = "Meals"),
                expense(2, "2026-11-03", 2000, category = "Lodging"),
                expense(3, "2026-11-04", 500),
            ),
        )
        val texts = pages.texts()
        val total = texts.first { it.text == "Total (3 expenses)" }
        val block = texts.dropWhile { it.text != "By category" }.takeWhile { it.style != TextStyle.Small }
        assertEquals(listOf("By category", "Lodging", "20.00 EUR", "Meals", "13.37 EUR", "No category", "5.00 EUR"), block.map { it.text })
        assertTrue(block.all { it.baseline > total.baseline })
        assertTrue(block.first { it.text == "By category" }.style == TextStyle.Bold)
        assertEquals("38.37 EUR", texts.first { it.baseline == total.baseline && it.rightAligned }.text)
    }

    @Test
    fun startsTheTotalAndTheCategoryTotalsAtTheLeftEdge() {
        val texts = layout(listOf(expense(1, "2026-11-02", 1250, category = "Meals"), expense(2, "2026-11-03", 500))).texts()
        val left = texts.first { it.text == "#" }.x
        for (label in listOf("Total (2 expenses)", "By category", "Meals", "No category")) {
            assertEquals(left, texts.first { it.text == label }.x, label)
        }
    }

    @Test
    fun putsTheNotesBelowTheTotalAndTheCategoryTotals() {
        val texts = layout(listOf(expense(1, "2026-11-02", 1250, "CHF", "1.0696", category = "Meals"))).texts()
        val note = texts.first { it.text.startsWith("Other rates") }
        assertTrue(note.baseline > texts.first { it.text == "Meals" }.baseline)
        assertTrue(texts.indexOf(note) > texts.indexOfFirst { it.text == "Meals" })
    }

    @Test
    fun keepsTheTotalTheCategoryTotalsAndTheNotesOnOnePage() {
        for (rows in 1..80) {
            val last = expense(200, "2026-11-30", 1250, "CHF", "1.0696", category = "Meals")
            val pages = layout(many(rows) + last).map { page -> page.draws.filterIsInstance<DrawText>().map { it.text } }
            val summary = pages.single { page -> page.any { it.startsWith("Total (") } }
            for (expected in listOf("By category", "Meals", "No category")) assertTrue(expected in summary, "$rows rows: $expected")
            assertTrue(summary.any { it.startsWith("Other rates") }, "$rows rows: the note")
        }
    }

    @Test
    fun theCategoryBlockSplitsAcrossPagesWithoutLeavingThePageOrItsHeadingAlone() {
        val categories = (1..80).map { expense(it.toLong(), "2026-11-02", 100, category = "Category %02d".format(it)) }
        val pages = layout(categories + expense(200, "2026-11-03", 100), paper = PaperSize.Letter)
        val names = pages.texts().filter { it.text.startsWith("Category") || it.text == "No category" }
        assertEquals(81, names.size)
        for (draw in pages.flatMap { it.draws }) assertTrue(draw !is DrawText || draw.baseline <= PaperSize.Letter.height - 25f)
    }

    @Test
    fun namesTheTagInTheHeader() {
        val expenses = listOf(expense(1, "2026-11-02", 1000, tags = listOf("trip")), expense(2, "2026-11-03", 2000))
        val texts = layout(expenses, tag = "trip").texts().map { it.text }
        assertTrue("Tag: trip" in texts)
        assertTrue("Total (1 expense)" in texts && "10.00 EUR" in texts && "20.00 EUR" !in texts)
        assertEquals(texts.indexOf("Period: November 2026") + 1, texts.indexOf("Tag: trip"))
    }

    @Test
    fun theHeadingOfAReportOfWhatIsOwedSaysWhomItIsOwedTo() {
        val expenses = listOf(expense(1, "2026-11-02", 1000))
        fun heading(owedTo: Creditor?, words: ReportTexts) = layout(expenses, words = words, owedTo = owedTo).texts().map { it.text }.take(5)

        assertEquals(listOf("Expense report", "Account: Travel (EUR)", "Owed to Mia", "Period: November 2026", "Created: 2026-12-01"), heading(Creditor("Mia"), EnglishReportTexts))
        assertEquals("Owed to me", heading(Creditor(null), EnglishReportTexts)[2])
        assertEquals("Mia geschuldet", heading(Creditor("Mia"), GermanReportTexts)[2])
        assertEquals("Mir geschuldet", heading(Creditor(null), GermanReportTexts)[2])
        assertEquals("Period: November 2026", heading(null, EnglishReportTexts)[2])
    }

    @Test
    fun theGermanReportNamesTheTagAndTheShareOfAPhoto() {
        val expenses = listOf(
            expense(1, "2026-11-02", 9000, tags = listOf("trip"), photo = "photos/1.jpg", share = Share.of(1, 3)!!),
            expense(2, "2026-11-03", 2000),
        )
        val pages = layout(expenses, GERMAN_LOCALE, tag = "trip", words = GermanReportTexts) { photo(0.5f) }
        val texts = pages.texts().map { it.text }
        assertTrue("Label: trip" in texts, "$texts")
        assertEquals(texts.indexOf("Zeitraum: November 2026") + 1, texts.indexOf("Label: trip"))
        assertTrue("#1 · 2026-11-02 · 90,00 EUR · Anteil 1/3" in pages.drop(1).texts().map { it.text }, "$texts")
    }

    /** An expense of several pages, one for each of the [kinds] of receipt; the pages are named after the kind, the expense and the page. */
    private fun bundle(id: Int, vararg kinds: String, comment: String = "") = expense(
        id.toLong(), "2026-11-%02d".format(id), 100, comment = comment,
        pages = kinds.mapIndexed { index, kind -> PhotoPage("$kind$id.${index + 1}", PRINT.getValue(kind)) },
    )

    private fun List<ReportPage>.pagePaths() = photos().map { page -> page.map { it.path } }

    @Test
    fun printsEveryPageInOrderWithItsNumberAndPage() {
        val pages = layout(listOf(scanned(1, "slip"), bundle(7, "slip", "slip", "slip")), photoSize = ::size)
        assertEquals(listOf(listOf("slip1", "slip7.1"), listOf("slip7.2", "slip7.3")), pages.pagePaths())
        val captions = pages.drop(1).texts().map { it.text }.filter { it.startsWith("#") }
        assertEquals(
            listOf("#1 · 2026-11-01 · 1.00 EUR", "#2, page 1 of 3 · 2026-11-07 · 1.00 EUR", "#2, page 2 of 3 · 2026-11-07 · 1.00 EUR", "#2, page 3 of 3 · 2026-11-07 · 1.00 EUR"),
            captions,
        )
    }

    @Test
    fun judgesEachPageByItsOwnLines() {
        for (paper in PaperSize.entries) {
            val pages = layout(listOf(bundle(7, "slip", "bill", "slip", "slip")), paper = paper, photoSize = ::size)
            assertEquals(listOf(listOf("slip7.1"), listOf("bill7.2"), listOf("slip7.3", "slip7.4")), pages.pagePaths(), "$paper")
            assertEquals(listOf(listOf(false), listOf(true), listOf(false, false)), pages.photos().map { page -> page.map { it.fullPage } }, "$paper")
        }
    }

    @Test
    fun keepsAPageWithoutLinesInItsHalfWhileAnotherPageGetsAPage() {
        val noLines = expense(7, "2026-11-07", 100, pages = listOf(PhotoPage("bill7.1", PRINT.getValue("bill")), PhotoPage("bill7.2", null)))
        val photos = layout(listOf(noLines), photoSize = ::size).photos()
        assertEquals(listOf(listOf(true), listOf(false)), photos.map { page -> page.map { it.fullPage } })
    }

    @Test
    fun putsTheCommentUnderTheFirstPageOnly() {
        for (paper in PaperSize.entries) {
            val page = layout(listOf(bundle(7, "slip", "slip", comment = "Hotel, three nights")), paper = paper, photoSize = ::size).last()
            val comment = page.comments(paper).single()
            assertEquals("Hotel, three nights", comment.text, "$paper")
            assertEquals(page.photos()[0].left, comment.x, "$paper")
        }
    }

    @Test
    fun keepsTheCommentOnTheFirstPageWhenItGetsAPageOfItsOwn() {
        val pages = layout(listOf(bundle(7, "bill", "slip", comment = "Dinner")), photoSize = ::size)
        assertEquals(listOf("Dinner"), pages[1].comments(PaperSize.A4).map { it.text })
        assertEquals(emptyList(), pages[2].comments(PaperSize.A4))
    }

    @Test
    fun keepsTheTwoPagesOfAnExpenseOnOneSheetWhenTheyFitOnANewOne() {
        val pages = layout(listOf(scanned(1, "slip"), bundle(2, "slip", "slip"), scanned(3, "slip")), photoSize = ::size)
        assertEquals(listOf(listOf("slip1"), listOf("slip2.1", "slip2.2"), listOf("slip3")), pages.pagePaths())
    }

    @Test
    fun fillsTheSheetWhenTheExpenseNeedsAsManyEitherWay() {
        val pages = layout(listOf(scanned(1, "slip"), bundle(2, "slip", "slip", "slip")), photoSize = ::size)
        assertEquals(listOf(listOf("slip1", "slip2.1"), listOf("slip2.2", "slip2.3")), pages.pagePaths())
    }

    @Test
    fun followsAFullPagePageWithTheNextExpenseOnANewSheet() {
        val pages = layout(listOf(bundle(1, "bill", "slip"), bundle(2, "slip", "slip")), photoSize = ::size)
        assertEquals(listOf(listOf("bill1.1"), listOf("slip1.2"), listOf("slip2.1", "slip2.2")), pages.pagePaths())
    }

    @Test
    fun printsAReportOfSinglePhotosAsBefore() {
        val single = layout(listOf(scanned(1, "slip"), scanned(2, "bill"), scanned(3, "slip")), photoSize = ::size)
        val again = layout(listOf(bundle(1, "slip"), bundle(2, "bill"), bundle(3, "slip")), photoSize = ::size)
        fun List<ReportPage>.unnamed() = map { page -> page.draws.map { if (it is DrawPhoto) it.copy(path = "") else it } }
        assertEquals(single.unnamed(), again.unnamed())
    }

    @Test
    fun leavesOutAPhotoThatWasRemoved() {
        val hidden = expense(
            1, "2026-11-01", 100, comment = "word ".repeat(30),
            pages = listOf(PhotoPage("slip1.1", removed = true), PhotoPage("slip1.2", removed = true)),
        )
        val pages = layout(listOf(hidden, scanned(2, "slip")), photoSize = ::size)
        assertEquals(listOf(listOf("slip2")), pages.pagePaths())
        val texts = pages.texts().map { it.text }
        assertFalse(EnglishReportTexts.photoUnavailable in texts, "$texts")
        // Its comment has no photo to go under, so the table has all of it.
        assertTrue(listOf(pages.first()).noteLines().size > 1)
    }

    @Test
    fun cutsTheCommentInTheTableToOneLineForAnExpenseWithPages() {
        val pages = layout(listOf(bundle(7, "slip", "slip", comment = "word ".repeat(30))), photoSize = ::size)
        assertEquals(1, listOf(pages.first()).noteLines().size)
    }
}
