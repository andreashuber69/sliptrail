package app.sliptrail.core.parser

import app.sliptrail.core.parser.Confidence.HIGH
import app.sliptrail.core.parser.Confidence.LOW
import app.sliptrail.core.parser.Confidence.MEDIUM
import app.sliptrail.core.parser.Reason.Key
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
    // Any reason: the tests that use it check which page it is said to come from, not what it says.
    private val read = Reason(Key.ONLY_DATE)

    private fun reason(key: Key, vararg args: Any) = Reason(key, args.toList())

    private fun labeled(label: String) = reason(Key.LABELED, label)

    private fun matches(vararg checks: Reason) = reason(Key.MATCHES, listed(checks.toList()))

    private val largest = reason(Key.NO_TOTAL_ROW) and reason(Key.LARGEST_AMOUNT)

    private val cardPayment = reason(Key.NO_TOTAL_ROW) and reason(Key.CARD_PAYMENT)

    private fun <T> field(value: T, confidence: Confidence = HIGH, reason: Reason = read, alternatives: List<T> = emptyList()) =
        Field(value, confidence, Evidence(emptyList(), reason), alternatives)

    private fun page(
        date: Field<LocalDate>? = null,
        time: Field<LocalTime>? = null,
        total: Field<BigDecimal>? = null,
        currency: Field<String>? = null,
        merchant: Field<String>? = null,
    ) = ParsedReceipt(date, time, total, currency, merchant)

    private fun date(text: String, confidence: Confidence = HIGH, reason: Reason = read, vararg others: String) =
        field(LocalDate.parse(text), confidence, reason, others.map(LocalDate::parse))

    private fun time(text: String, confidence: Confidence = HIGH) = field(LocalTime.parse(text), confidence)

    private fun total(text: String, confidence: Confidence = HIGH, reason: Reason = read) = field(BigDecimal(text), confidence, reason)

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
            page(total = total("570.00", LOW, largest)),
            page(total = total("655.40", LOW, largest)),
            page(total = total("712.10", HIGH, labeled("total") and matches(reason(Key.CARD_PAYMENT)))),
            page(merchant = field("CONDITIONS DE SÉJOUR", LOW)),
        )
        assertEquals(BigDecimal("712.10"), merged.total?.value)
        assertEquals(HIGH, merged.total?.confidence)
        assertEquals("labeled “total”; matches card payment (page 3)", merged.total?.evidence?.reason?.english)
    }

    @Test
    fun theTotalIsReadOnThePageThatIsSurestOfIt() {
        // A bill whose items add up to its total, and the card slip that only labels it.
        val bill = page(total = total("512.40", HIGH, labeled("summe") and matches(reason(Key.ITEMS_SUM, 4))), currency = field("EUR"))
        val slip = page(total = total("512.40", MEDIUM, labeled("betrag")), currency = field("EUR", MEDIUM))
        val merged = merge(bill, slip)
        assertEquals(HIGH, merged.total?.confidence)
        assertEquals("labeled “summe”; matches sum of 4 items (page 1)", merged.total?.evidence?.reason?.english)
        assertEquals(HIGH, merged.currency?.confidence)
        assertEquals(read.onPage(1), merged.currency?.evidence?.reason)
        // Of pages as sure, the last.
        assertEquals(read.onPage(2), merge(page(total = total("512.40")), page(total = total("512.40"))).total?.evidence?.reason)
        // A bill that prints whole euros ("12,-"), and its card slip with the cents.
        val whole = merge(page(total = total("12")), page(total = total("12.00", MEDIUM, labeled("importo"))))
        assertEquals(HIGH, whole.total?.confidence)
        assertEquals(read.onPage(1), whole.total?.evidence?.reason)
    }

    @Test
    fun aLargerAmountOnAnotherPageMakesTheTotalLow() {
        // A card slip with a tip, then the restaurant bill it paid.
        val tip = merge(page(total = total("46.00")), page(total = total("42.00", HIGH, labeled("totale"))))
        assertEquals(BigDecimal("42.00"), tip.total?.value)
        assertEquals(LOW, tip.total?.confidence)
        assertEquals("page 1 shows a larger amount (page 2)", tip.total?.evidence?.reason?.english)

        // A terms page whose card fee is read as a card payment; the page with the largest amount is named.
        val fee = merge(
            page(total = total("304.00", LOW, largest)),
            page(total = total("367.00")),
            page(total = total("2.50", MEDIUM, cardPayment)),
        )
        assertEquals(BigDecimal("2.50"), fee.total?.value)
        assertEquals(LOW, fee.total?.confidence)
        assertEquals("page 2 shows a larger amount (page 3)", fee.total?.evidence?.reason?.english)
    }

    @Test
    fun aSurerReadingOfAnotherAmountMakesTheTotalLow() {
        // A terms page whose card deposit, larger than the bill, is read as a card payment.
        val deposit = merge(page(total = total("367.00")), page(total = total("500.00", MEDIUM, cardPayment)))
        assertEquals(BigDecimal("500.00"), deposit.total?.value)
        assertEquals(LOW, deposit.total?.confidence)
        assertEquals("page 1 is surer of another amount (page 2)", deposit.total?.evidence?.reason?.english)
        // A bill and the card slip of its tip, which is as much a guess.
        val tip = merge(page(total = total("512.40")), page(total = total("530.00", MEDIUM, labeled("betrag"))))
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
        assertEquals("nothing could be read on page 2 (page 1)", merged.total?.evidence?.reason?.english)
        // A tip slip that could not be read, before the bill it paid; or the bill's pages in the wrong order.
        val before = merge(empty, page(total = total("304.00")))
        assertEquals(LOW, before.total?.confidence)
        assertEquals("nothing could be read on page 1 (page 2)", before.total?.evidence?.reason?.english)
    }

    @Test
    fun aTotalThatTheLastPageOnlyGuessedStaysLow() {
        // The subtotal carried forward on the first page, and the last page, where OCR missed the total row but read
        // the line that brings the subtotal forward.
        val merged = merge(page(total = total("304.00")), page(total = total("304.00", LOW, largest)))
        assertEquals(LOW, merged.total?.confidence)
        assertEquals("no total row; largest amount (page 2)", merged.total?.evidence?.reason?.english)
    }

    @Test
    fun theMerchantComesFromTheFirstPageOnly() {
        val name = field("HOTEL BEISPIEL", MEDIUM, reason(Key.NAME_LARGEST))
        val merged = merge(page(merchant = name), page(merchant = field("Minibar", LOW)))
        assertEquals("HOTEL BEISPIEL", merged.merchant?.value)
        assertEquals(MEDIUM, merged.merchant?.confidence)
        assertEquals("the largest print at the top (page 1)", merged.merchant?.evidence?.reason?.english)
        // The top of a later page is the middle of the bill.
        assertNull(merge(empty, page(merchant = field("Minibar", LOW))).merchant)
    }

    @Test
    fun thePayeeOfASlipOnALaterPageIsTheMerchantUnlessTheFirstPageIsSure() {
        val payee = page(merchant = field("Musterwerk AG", LOW, reason(Key.NAME_PAYEE)))
        for (first in listOf(page(merchant = field("Herr", LOW, reason(Key.NAME_FIRST_LINE))), empty)) {
            val merged = merge(first, page(), payee)
            assertEquals("Musterwerk AG", merged.merchant?.value)
            assertEquals(LOW, merged.merchant?.confidence)
            assertEquals("the payee of the payment slip, who may not be the shop (page 3)", merged.merchant?.evidence?.reason?.english)
        }
        assertEquals("MUSTERWERK", merge(page(merchant = field("MUSTERWERK", MEDIUM, reason(Key.NAME_LARGEST))), payee).merchant?.value)
    }

    @Test
    fun dateAndTimeComeFromThePageWithTheLatestOfThem() {
        // The bill printed on the evening before, the card slip on the morning after.
        val bill = page(date("2026-12-09"), time("21:40"))
        val paid = merge(bill, page(date("2026-12-10")))
        assertEquals(LocalDate.of(2026, 12, 10), paid.date?.value)
        assertNull(paid.time, "the time of another page")
        assertEquals("latest of 2 different dates on the pages (page 2)", paid.date?.evidence?.reason?.english)

        // On the same day, the page with a time is the later one, whichever comes first.
        for (pages in listOf(listOf(bill, page(date("2026-12-09", MEDIUM))), listOf(page(date("2026-12-09", MEDIUM)), bill))) {
            val merged = mergePages(pages, testToday)
            assertEquals(LocalTime.of(21, 40), merged.time?.value)
            assertEquals(HIGH, merged.date?.confidence)
            assertEquals(read.onPage(pages.indexOf(bill) + 1), merged.date?.evidence?.reason)
            assertEquals(read.onPage(pages.indexOf(bill) + 1), merged.time?.evidence?.reason)
        }
    }

    @Test
    fun pagesWithDifferentDatesMakeTheDateLowAndOfferTheOthers() {
        // The invoice's date on the first page, the days of the stay on the items of the second.
        val merged = merge(
            page(date("2026-12-09", MEDIUM, reason(Key.BEST_PLACED_DATES, 2), "2026-12-07")),
            page(date("2026-12-08", LOW, reason(Key.LATEST_DATES, 2), "2026-12-07")),
            page(total = total("712.10")),
        )
        assertEquals(LocalDate.of(2026, 12, 9), merged.date?.value)
        assertEquals(LOW, merged.date?.confidence)
        assertEquals("latest of 2 different dates on the pages (page 1)", merged.date?.evidence?.reason?.english)
        // Best first: the other pages' dates, then the ones that the pages read as less likely.
        assertEquals(listOf("2026-12-08", "2026-12-07").map(LocalDate::parse), merged.date?.alternatives)
    }

    @Test
    fun aFieldThatItsPageReadLowKeepsItsReasonBeforeTheDoubt() {
        val cutOff = date("2026-11-28", LOW, reason(Key.YEAR_CUT_OFF))
        val merged = merge(page(date("2026-11-20")), page(cutOff))
        assertEquals(LOW, merged.date?.confidence)
        assertEquals("the year may be cut off; latest of 2 different dates on the pages (page 2)", merged.date?.evidence?.reason?.english)
        assertEquals(listOf(LocalDate.of(2026, 11, 20)), merged.date?.alternatives)

        val guess = merge(page(total = total("36.00"), currency = field("EUR", LOW, reason(Key.NO_SIGN))), page(currency = field("CHF", LOW)))
        assertEquals("no currency sign; guessed from VAT numbers and tax words; the pages show several currencies: EUR, CHF (page 1)", guess.currency?.evidence?.reason?.english)
    }

    @Test
    fun differentTimesOnTheDateMakeTheTimeLow() {
        // The bill printed before the card slip, on the same day; the time of another day doesn't count.
        val merged = merge(page(date("2026-12-08"), time("23:10")), page(date("2026-12-09"), time("10:58")), page(date("2026-12-09"), time("11:02")))
        assertEquals(LocalTime.of(11, 2), merged.time?.value)
        assertEquals(LOW, merged.time?.confidence)
        assertEquals("latest of 2 different times on the pages (page 3)", merged.time?.evidence?.reason?.english)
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
        assertEquals(read.onPage(2), merged.date?.evidence?.reason)
    }

    @Test
    fun withoutADateTheTimeComesFromThePageWithTheLatest() {
        val merged = merge(page(time = time("10:58")), page(time = time("11:02")), empty)
        assertNull(merged.date)
        assertEquals(LocalTime.of(11, 2), merged.time?.value)
        assertEquals(LOW, merged.time?.confidence)
        assertEquals("latest of 2 different times on the pages (page 2)", merged.time?.evidence?.reason?.english)
    }

    @Test
    fun aDateAfterTomorrowCountsOnlyIfEveryPagesDateIs() {
        // testToday is 2030-01-01: a misread year, or a deadline without its word, on the second page.
        val merged = merge(page(date("2029-12-30"), time("09:12")), page(date("2031-03-15"), time("10:00")))
        assertEquals(LocalDate.of(2029, 12, 30), merged.date?.value)
        assertEquals(HIGH, merged.date?.confidence)
        assertEquals(emptyList(), merged.date?.alternatives)
        assertEquals(LocalTime.of(9, 12), merged.time?.value)

        val future = merge(page(date("2031-03-15", LOW, reason(Key.ALL_DATES_FUTURE))), page(time = time("10:00")))
        assertEquals(LocalDate.of(2031, 3, 15), future.date?.value)
        assertEquals("every date on the receipt is in the future (page 1)", future.date?.evidence?.reason?.english)
        assertNull(future.time)
    }

    @Test
    fun theCurrencyComesFromTheTotalsPageOrElseTheFirstThatShowsOne() {
        val total = total("712.10")
        val onTotal = merge(page(currency = field("CHF", MEDIUM)), page(total = total, currency = field("CHF")))
        assertEquals(HIGH, onTotal.currency?.confidence)
        assertEquals(read.onPage(2), onTotal.currency?.evidence?.reason)

        val elsewhere = merge(empty, page(currency = field("CHF", LOW)), page(currency = field("CHF", MEDIUM)), page(total = total))
        assertEquals("CHF", elsewhere.currency?.value)
        assertEquals(MEDIUM, elsewhere.currency?.confidence)
        assertEquals(read.onPage(3), elsewhere.currency?.evidence?.reason)

        // A sign printed on the first page is surer than a guess from the tax words beside the total.
        val guessed = merge(page(currency = field("CHF", MEDIUM)), page(total = total, currency = field("CHF", LOW)))
        assertEquals(MEDIUM, guessed.currency?.confidence)
        assertEquals(read.onPage(1), guessed.currency?.evidence?.reason)
    }

    @Test
    fun pagesWithDifferentCurrenciesMakeTheCurrencyLow() {
        // A bill in euros and a card slip that charged it in francs.
        val merged = merge(page(total = total("412.00"), currency = field("EUR")), page(total = total("389.15"), currency = field("CHF")))
        assertEquals(BigDecimal("389.15"), merged.total?.value)
        assertEquals("CHF", merged.currency?.value)
        assertEquals(LOW, merged.currency?.confidence)
        assertEquals("the pages show several currencies: CHF, EUR (page 2)", merged.currency?.evidence?.reason?.english)

        // A bill that names its currency on the first page, and whose tax words beside the total suggest another.
        val guessed = merge(page(currency = field("CHF", MEDIUM)), page(total = total("362.00"), currency = field("EUR", LOW, reason(Key.NO_SIGN))))
        assertEquals("CHF", guessed.currency?.value)
        assertEquals(LOW, guessed.currency?.confidence)
        assertEquals("the pages show several currencies: CHF, EUR (page 1)", guessed.currency?.evidence?.reason?.english)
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
                val page = pages[Regex("\\(page (\\d+)\\)$").find(read.evidence.reason.english)!!.groupValues[1].toInt() - 1]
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
