package app.sliptrail.core.parser

import app.sliptrail.core.parser.Confidence.HIGH
import app.sliptrail.core.parser.Confidence.LOW
import app.sliptrail.core.parser.Confidence.MEDIUM
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PagesTest {
    private fun <T> field(value: T, confidence: Confidence = HIGH, reason: String = "read", alternatives: List<T> = emptyList()) =
        Field(value, confidence, Evidence(emptyList(), reason), alternatives)

    private fun page(
        date: Field<LocalDate>? = null,
        time: Field<LocalTime>? = null,
        total: Field<BigDecimal>? = null,
        currency: Field<String>? = null,
        merchant: Field<String>? = null,
    ) = ParsedReceipt(date, time, total, currency, merchant)

    private fun date(text: String, confidence: Confidence = HIGH, reason: String = "read", vararg others: String) =
        field(LocalDate.parse(text), confidence, reason, others.map(LocalDate::parse))

    private fun time(text: String, confidence: Confidence = HIGH) = field(LocalTime.parse(text), confidence)

    private fun total(text: String, confidence: Confidence = HIGH, reason: String = "read") = field(BigDecimal(text), confidence, reason)

    private fun merge(vararg pages: ParsedReceipt) = mergePages(pages.toList(), testToday)

    private val empty = page()

    @Test
    fun aSinglePageIsReadAsItIs() {
        val page = page(date("2026-12-09", LOW), time("18:30"), total("12.60"), field("EUR"), field("BEISPIEL", MEDIUM))
        assertSame(page, merge(page))
    }

    @Test
    fun aReceiptHasPages() {
        assertFailsWith<IllegalArgumentException> { merge() }
    }

    @Test
    fun theTotalComesFromTheLastPageThatShowsOne() {
        // A subtotal carried forward on the first and second page, the total on the third, and terms on the fourth,
        // whose heading is taken for a name.
        val merged = merge(
            page(total = total("570.00", LOW, "no total row; largest amount")),
            page(total = total("655.40", LOW, "no total row; largest amount")),
            page(total = total("712.10", HIGH, "labelled “total”; matches card payment")),
            page(merchant = field("CONDITIONS DE SÉJOUR", LOW)),
        )
        assertEquals(BigDecimal("712.10"), merged.total?.value)
        assertEquals(HIGH, merged.total?.confidence)
        assertEquals("labelled “total”; matches card payment (page 3)", merged.total?.evidence?.reason)
    }

    @Test
    fun theTotalIsReadOnThePageThatIsSurestOfIt() {
        // A bill whose items add up to its total, and the card slip that only labels it.
        val bill = page(total = total("512.40", HIGH, "labelled “summe”; matches sum of 4 items"), currency = field("EUR"))
        val slip = page(total = total("512.40", MEDIUM, "labelled “betrag”"), currency = field("EUR", MEDIUM))
        val merged = merge(bill, slip)
        assertEquals(HIGH, merged.total?.confidence)
        assertEquals("labelled “summe”; matches sum of 4 items (page 1)", merged.total?.evidence?.reason)
        assertEquals(HIGH, merged.currency?.confidence)
        assertEquals("read (page 1)", merged.currency?.evidence?.reason)
        // Of pages as sure, the last.
        assertEquals("read (page 2)", merge(page(total = total("512.40")), page(total = total("512.40"))).total?.evidence?.reason)
        // A bill that prints whole euros ("12,-"), and its card slip with the cents.
        val whole = merge(page(total = total("12")), page(total = total("12.00", MEDIUM, "labelled “importo”")))
        assertEquals(HIGH, whole.total?.confidence)
        assertEquals("read (page 1)", whole.total?.evidence?.reason)
    }

    @Test
    fun aLargerAmountOnAnotherPageMakesTheTotalLow() {
        // A card slip with a tip, then the restaurant bill it paid.
        val tip = merge(page(total = total("46.00")), page(total = total("42.00", HIGH, "labelled “totale”")))
        assertEquals(BigDecimal("42.00"), tip.total?.value)
        assertEquals(LOW, tip.total?.confidence)
        assertEquals("page 1 shows a larger amount (page 2)", tip.total?.evidence?.reason)

        // A terms page whose card fee is read as a card payment; the page with the largest amount is named.
        val fee = merge(
            page(total = total("304.00", LOW, "no total row; largest amount")),
            page(total = total("367.00")),
            page(total = total("2.50", MEDIUM, "no total row; card payment")),
        )
        assertEquals(BigDecimal("2.50"), fee.total?.value)
        assertEquals(LOW, fee.total?.confidence)
        assertEquals("page 2 shows a larger amount (page 3)", fee.total?.evidence?.reason)
    }

    @Test
    fun aSurerReadingOfAnotherAmountMakesTheTotalLow() {
        // A terms page whose card deposit, larger than the bill, is read as a card payment.
        val deposit = merge(page(total = total("367.00")), page(total = total("500.00", MEDIUM, "no total row; card payment")))
        assertEquals(BigDecimal("500.00"), deposit.total?.value)
        assertEquals(LOW, deposit.total?.confidence)
        assertEquals("page 1 is surer of another amount (page 2)", deposit.total?.evidence?.reason)
        // A bill and the card slip of its tip, which is as much a guess.
        val tip = merge(page(total = total("512.40")), page(total = total("530.00", MEDIUM, "labelled “betrag”")))
        assertEquals(BigDecimal("530.00"), tip.total?.value)
        assertEquals(LOW, tip.total?.confidence)
        // A surer reading of the same amount is no doubt.
        assertEquals(HIGH, merge(page(total = total("512.40")), page(total = total("512.40", MEDIUM))).total?.confidence)
    }

    @Test
    fun aPageWithoutAReadingMakesTheTotalLow() {
        // A bill whose last page could not be read, so that its total is the subtotal carried forward.
        val merged = merge(page(total = total("304.00")), empty)
        assertEquals(LOW, merged.total?.confidence)
        assertEquals("nothing could be read on page 2 (page 1)", merged.total?.evidence?.reason)
        // A tip slip that could not be read, before the bill it paid; or the bill's pages in the wrong order.
        val before = merge(empty, page(total = total("304.00")))
        assertEquals(LOW, before.total?.confidence)
        assertEquals("nothing could be read on page 1 (page 2)", before.total?.evidence?.reason)
    }

    @Test
    fun aTotalThatTheLastPageOnlyGuessedStaysLow() {
        // The subtotal carried forward on the first page, and the last page, where OCR missed the total row but read
        // the line that brings the subtotal forward.
        val merged = merge(page(total = total("304.00")), page(total = total("304.00", LOW, "no total row; largest amount")))
        assertEquals(LOW, merged.total?.confidence)
        assertEquals("no total row; largest amount (page 2)", merged.total?.evidence?.reason)
    }

    @Test
    fun theMerchantComesFromTheFirstPageOnly() {
        val name = field("HOTEL BEISPIEL", MEDIUM, "the largest print at the top")
        val merged = merge(page(merchant = name), page(merchant = field("Minibar", LOW)))
        assertEquals("HOTEL BEISPIEL", merged.merchant?.value)
        assertEquals(MEDIUM, merged.merchant?.confidence)
        assertEquals("the largest print at the top (page 1)", merged.merchant?.evidence?.reason)
        // The top of a later page is the middle of the bill.
        assertNull(merge(empty, page(merchant = field("Minibar", LOW))).merchant)
    }

    @Test
    fun dateAndTimeComeFromThePageWithTheLatestOfThem() {
        // The bill printed on the evening before, the card slip on the morning after.
        val bill = page(date("2026-12-09"), time("21:40"))
        val paid = merge(bill, page(date("2026-12-10")))
        assertEquals(LocalDate.of(2026, 12, 10), paid.date?.value)
        assertNull(paid.time, "the time of another page")
        assertEquals("latest of 2 different dates on the pages (page 2)", paid.date?.evidence?.reason)

        // On the same day, the page with a time is the later one, whichever comes first.
        for (pages in listOf(listOf(bill, page(date("2026-12-09", MEDIUM))), listOf(page(date("2026-12-09", MEDIUM)), bill))) {
            val merged = mergePages(pages, testToday)
            assertEquals(LocalTime.of(21, 40), merged.time?.value)
            assertEquals(HIGH, merged.date?.confidence)
            assertEquals("read (page ${pages.indexOf(bill) + 1})", merged.date?.evidence?.reason)
            assertEquals("read (page ${pages.indexOf(bill) + 1})", merged.time?.evidence?.reason)
        }
    }

    @Test
    fun pagesWithDifferentDatesMakeTheDateLowAndOfferTheOthers() {
        // The invoice's date on the first page, the days of the stay on the items of the second.
        val merged = merge(
            page(date("2026-12-09", MEDIUM, "best placed of 2 different dates", "2026-12-07")),
            page(date("2026-12-08", LOW, "latest of 2 different dates", "2026-12-07")),
            page(total = total("712.10")),
        )
        assertEquals(LocalDate.of(2026, 12, 9), merged.date?.value)
        assertEquals(LOW, merged.date?.confidence)
        assertEquals("latest of 2 different dates on the pages (page 1)", merged.date?.evidence?.reason)
        // Best first: the other pages' dates, then the ones that the pages read as less likely.
        assertEquals(listOf("2026-12-08", "2026-12-07").map(LocalDate::parse), merged.date?.alternatives)
    }

    @Test
    fun aFieldThatItsPageReadLowKeepsItsReasonBeforeTheDoubt() {
        val cutOff = date("2026-11-28", LOW, "the year may be cut off")
        val merged = merge(page(date("2026-11-20")), page(cutOff))
        assertEquals(LOW, merged.date?.confidence)
        assertEquals("the year may be cut off; latest of 2 different dates on the pages (page 2)", merged.date?.evidence?.reason)
        assertEquals(listOf(LocalDate.of(2026, 11, 20)), merged.date?.alternatives)

        val guess = merge(page(total = total("36.00"), currency = field("EUR", LOW, "guessed from tax words")), page(currency = field("CHF", LOW)))
        assertEquals("guessed from tax words; the pages show several currencies: EUR, CHF (page 1)", guess.currency?.evidence?.reason)
    }

    @Test
    fun differentTimesOnTheDateMakeTheTimeLow() {
        // The bill printed before the card slip, on the same day; the time of another day doesn't count.
        val merged = merge(page(date("2026-12-08"), time("23:10")), page(date("2026-12-09"), time("10:58")), page(date("2026-12-09"), time("11:02")))
        assertEquals(LocalTime.of(11, 2), merged.time?.value)
        assertEquals(LOW, merged.time?.confidence)
        assertEquals("latest of 2 different times on the pages (page 3)", merged.time?.evidence?.reason)
        assertEquals(listOf(LocalDate.of(2026, 12, 8)), merged.date?.alternatives)

        val sameTime = merge(page(date("2026-12-09"), time("11:02")), page(date("2026-12-09"), time("11:02")))
        assertEquals(HIGH, sameTime.date?.confidence)
        assertEquals(HIGH, sameTime.time?.confidence)
        assertEquals(emptyList(), sameTime.date?.alternatives)
    }

    @Test
    fun ofPagesWithTheSameDateAndTimeTheSurerOneCountsThenTheFirst() {
        val merged = merge(page(date("2026-12-09", LOW)), page(date("2026-12-09", MEDIUM)), page(date("2026-12-09", MEDIUM)))
        assertEquals(MEDIUM, merged.date?.confidence)
        assertEquals("read (page 2)", merged.date?.evidence?.reason)
    }

    @Test
    fun withoutADateTheTimeComesFromThePageWithTheLatest() {
        val merged = merge(page(time = time("10:58")), page(time = time("11:02")), empty)
        assertNull(merged.date)
        assertEquals(LocalTime.of(11, 2), merged.time?.value)
        assertEquals(LOW, merged.time?.confidence)
        assertEquals("latest of 2 different times on the pages (page 2)", merged.time?.evidence?.reason)
    }

    @Test
    fun aDateAfterTomorrowCountsOnlyIfEveryPagesDateIs() {
        // testToday is 2030-01-01: a misread year, or a deadline without its word, on the second page.
        val merged = merge(page(date("2029-12-30"), time("09:12")), page(date("2031-03-15"), time("10:00")))
        assertEquals(LocalDate.of(2029, 12, 30), merged.date?.value)
        assertEquals(HIGH, merged.date?.confidence)
        assertEquals(emptyList(), merged.date?.alternatives)
        assertEquals(LocalTime.of(9, 12), merged.time?.value)

        val future = merge(page(date("2031-03-15", LOW, "every date on the receipt is in the future")), page(time = time("10:00")))
        assertEquals(LocalDate.of(2031, 3, 15), future.date?.value)
        assertEquals("every date on the receipt is in the future (page 1)", future.date?.evidence?.reason)
        assertNull(future.time)
    }

    @Test
    fun theCurrencyComesFromTheTotalsPageOrElseTheFirstThatShowsOne() {
        val total = total("712.10")
        val onTotal = merge(page(currency = field("CHF", MEDIUM)), page(total = total, currency = field("CHF")))
        assertEquals(HIGH, onTotal.currency?.confidence)
        assertEquals("read (page 2)", onTotal.currency?.evidence?.reason)

        val elsewhere = merge(empty, page(currency = field("CHF", LOW)), page(currency = field("CHF", MEDIUM)), page(total = total))
        assertEquals("CHF", elsewhere.currency?.value)
        assertEquals(MEDIUM, elsewhere.currency?.confidence)
        assertEquals("read (page 3)", elsewhere.currency?.evidence?.reason)

        // A sign printed on the first page is surer than a guess from the tax words beside the total.
        val guessed = merge(page(currency = field("CHF", MEDIUM)), page(total = total, currency = field("CHF", LOW)))
        assertEquals(MEDIUM, guessed.currency?.confidence)
        assertEquals("read (page 1)", guessed.currency?.evidence?.reason)
    }

    @Test
    fun pagesWithDifferentCurrenciesMakeTheCurrencyLow() {
        // A bill in euros and a card slip that charged it in francs.
        val merged = merge(page(total = total("412.00"), currency = field("EUR")), page(total = total("389.15"), currency = field("CHF")))
        assertEquals(BigDecimal("389.15"), merged.total?.value)
        assertEquals("CHF", merged.currency?.value)
        assertEquals(LOW, merged.currency?.confidence)
        assertEquals("the pages show several currencies: CHF, EUR (page 2)", merged.currency?.evidence?.reason)

        // A bill that names its currency on the first page, and whose tax words beside the total suggest another.
        val guessed = merge(page(currency = field("CHF", MEDIUM)), page(total = total("362.00"), currency = field("EUR", LOW, "guessed")))
        assertEquals("CHF", guessed.currency?.value)
        assertEquals(LOW, guessed.currency?.confidence)
        assertEquals("the pages show several currencies: CHF, EUR (page 1)", guessed.currency?.evidence?.reason)
    }

    @Test
    fun everyFieldIsItsPagesReadingAtMostAsSure() {
        val random = Random(4)
        repeat(1000) {
            val pages = List(random.nextInt(2, 5)) {
                fun <T> maybe(value: T) = if (random.nextBoolean()) field(value, Confidence.entries.random(random)) else null
                page(
                    maybe(LocalDate.of(2026, 12, random.nextInt(7, 10))), maybe(LocalTime.of(random.nextInt(9, 12), 0)),
                    maybe(BigDecimal(random.nextInt(1, 4))), maybe(listOf("EUR", "CHF").random(random)), maybe("Beispiel"),
                )
            }
            val merged = mergePages(pages, testToday)
            val fields = listOf<(ParsedReceipt) -> Field<*>?>({ it.date }, { it.time }, { it.total }, { it.currency }, { it.merchant })
            for (field in fields) {
                val read = field(merged) ?: continue
                val page = pages[Regex("\\(page (\\d+)\\)$").find(read.evidence.reason)!!.groupValues[1].toInt() - 1]
                assertEquals(field(page)?.value, read.value, "$pages")
                assertTrue(read.confidence <= field(page)!!.confidence, "$pages")
            }
        }
    }

    @Test
    fun pagesWithoutAReadingLeaveTheFieldsEmpty() {
        val merged = merge(empty, empty)
        assertEquals(page(), merged)
    }
}
