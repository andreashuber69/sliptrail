package app.sliptrail.core.search

import app.sliptrail.core.Share
import app.sliptrail.core.parser.Box
import app.sliptrail.core.parser.OcrLine
import app.sliptrail.core.report.PhotoPage
import app.sliptrail.core.report.ReportExpense
import app.sliptrail.core.report.ReportPeriod
import app.sliptrail.core.report.buildReport
import app.sliptrail.core.report.expense
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class ExpenseSearchTest {
    private val ocr = OcrLine.format(
        listOf(
            OcrLine("Rösti mit Spiegelei", Box(1234, 56, 780, 90)),
            OcrLine("TOTAL 12.50", Box(10, 2000, 400, 2040), 1.5f),
        ),
    )

    // Merchant, comment and OCR text, a category and a tag; in euros, the account's currency.
    private val lunch = expense(1, "2026-11-03", 1250, merchant = "Café Müller", comment = "Mit dem ÄRZTE-Team", category = "Meals", tags = listOf("Work"), photo = "a.jpg", ocr = ocr)

    // A Swiss receipt at a rate, nothing else set.
    private val taxi = expense(2, "2026-11-10", 2000, currency = "CHF", rate = "1.05", time = "09:30")

    // A third of a receipt in dollars, without a rate yet.
    private val hotel = expense(3, "2026-11-20", 30000, currency = "USD", share = checkNotNull(Share.of(1, 3)), merchant = "Hotel Bellevue", category = "Lodging", tags = listOf("Work", "Trip"))

    // A third of a receipt in the account's currency: 10.00 counts.
    private val shared = expense(4, "2026-12-01", 3000, share = checkNotNull(Share.of(1, 3)), tags = listOf("trip"))

    private val all = listOf(lunch, taxi, hotel, shared)

    private fun find(filter: ExpenseFilter, vararg expenses: ReportExpense = all.toTypedArray()) = search(expenses.map(::SearchableExpense), filter, "EUR")

    private fun ids(filter: ExpenseFilter) = find(filter).expenses.map { it.id }

    private fun query(text: String) = ids(ExpenseFilter(query = text))

    @Test
    fun findsTheMerchantTheCommentAndTheTextOfAPage() {
        assertEquals(listOf(1L), query("müller"))
        assertEquals(listOf(3L), query("bellevue"))
        assertEquals(listOf(1L), query("team"))
        assertEquals(listOf(1L), query("spiegelei"))
        assertEquals(listOf(1L), query("12.50"))
    }

    @Test
    fun findsTheCategoryAndTheTagsByName() {
        assertEquals(listOf(1L), query("meals"))
        assertEquals(listOf(3L), query("LODGING"))
        assertEquals(listOf(1L, 3L), query("work"))
        assertEquals(listOf(3L, 4L), query("trip"))
        assertEquals(listOf(3L), query("work trip"))
        assertEquals(listOf(3L), query("lodging bellevue"))
        assertEquals(emptyList(), query("meals bellevue"))
        // Neither a name nor its parts are found across the end of one field and the start of the next.
        assertEquals(emptyList(), query("mealswork"))
        assertEquals(emptyList(), query("worktrip"))
        // An expense with no category and no tags is not found by their absence.
        assertEquals(emptyList(), find(ExpenseFilter(query = "null"), taxi).expenses.map { it.id })
    }

    @Test
    fun takesAZeroBesideLettersForAnO() {
        val misread = expense(5, "2026-12-02", 900, merchant = "Trattoria R0ma")
        val typed = expense(6, "2026-12-03", 900, merchant = "Trattoria Roma")
        assertEquals(listOf(5L, 6L), find(ExpenseFilter(query = "roma"), misread, typed).expenses.map { it.id })
        assertEquals(listOf(5L, 6L), find(ExpenseFilter(query = "R0MA"), misread, typed).expenses.map { it.id })
    }

    @Test
    fun ignoresCaseAndAccentsOfBothSides() {
        assertEquals(listOf(1L), query("ärzte"))
        assertEquals(listOf(1L), query("Arzte"))
        assertEquals(listOf(1L), query("ÄRZTE"))
        assertEquals(listOf(1L), query("rosti"))
        assertEquals(listOf(1L), query("CAFE MULLER"))
        assertEquals(listOf(3L), query("bellevue"))
    }

    @Test
    fun readsTheTextOfAPageButNotItsBoxes() {
        // The stored text starts every line with the box and the angle: "1234 56 780 90 0.0|Rösti mit Spiegelei".
        assertEquals(listOf(1L), query("rösti"))
        for (number in listOf("1234", "56", "780", "90", "10", "2000", "400", "2040", "1.5", "0.0", "|")) {
            assertEquals(emptyList(), query(number), "found the box value $number")
        }
        // The same number as printed text is found.
        val printed = OcrLine.format(listOf(OcrLine("Nr 1234", Box(1234, 56, 780, 90))))
        assertEquals(listOf(5L), find(ExpenseFilter(query = "1234"), expense(5, "2026-11-01", 100, photo = "p.jpg", ocr = printed)).expenses.map { it.id })
    }

    @Test
    fun readsEveryPageAndSkipsAPageThatCouldNotBeRead() {
        val pages = listOf(
            PhotoPage("1.jpg", null),
            PhotoPage("2.jpg", OcrLine.format(listOf(OcrLine("Minibar", Box(0, 0, 10, 10))))),
        )
        val bill = expense(6, "2026-11-01", 100, pages = pages)
        assertEquals(listOf(6L), find(ExpenseFilter(query = "minibar"), bill).expenses.map { it.id })
        assertEquals(emptyList(), find(ExpenseFilter(query = "null"), bill).expenses.map { it.id })
    }

    @Test
    fun everyWordHasToOccurInAnyOrder() {
        assertEquals(listOf(1L), query("team müller"))
        assertEquals(listOf(1L), query("  müller   rosti "))
        assertEquals(emptyList(), query("müller bellevue"))
        // The words are not joined across the fields, so a phrase over the end of one and the start of the next is no match.
        assertEquals(emptyList(), query("mullermit"))
    }

    @Test
    fun anEmptyQueryAndNoFilterShowEverything() {
        assertEquals(listOf(1L, 2L, 3L, 4L), ids(ExpenseFilter()))
        assertEquals(listOf(1L, 2L, 3L, 4L), query("   "))
    }

    @Test
    fun keepsTheOrderItWasGiven() {
        assertEquals(listOf(4L, 3L, 1L), find(ExpenseFilter(), shared, hotel, lunch).expenses.map { it.id })
    }

    @Test
    fun filtersByDateWithBothEndsIncluded() {
        assertEquals(listOf(2L, 3L), ids(ExpenseFilter(from = LocalDate.of(2026, 11, 10), to = LocalDate.of(2026, 11, 20))))
        assertEquals(listOf(3L, 4L), ids(ExpenseFilter(from = LocalDate.of(2026, 11, 11))))
        assertEquals(listOf(1L), ids(ExpenseFilter(to = LocalDate.of(2026, 11, 9))))
        assertEquals(emptyList(), ids(ExpenseFilter(from = LocalDate.of(2026, 11, 21), to = LocalDate.of(2026, 11, 20))))
    }

    @Test
    fun filtersByTheAmountThatCountsInTheAccountsCurrency() {
        // 12.50, 21.00 (20.00 CHF at 1.05), none (pending), 10.00 (a third of 30.00).
        assertEquals(listOf(1L, 2L), ids(ExpenseFilter(minMinor = 1100, maxMinor = 2100)))
        assertEquals(listOf(1L, 4L), ids(ExpenseFilter(maxMinor = 1250)))
        assertEquals(listOf(1L, 2L), ids(ExpenseFilter(minMinor = 1250)))
        assertEquals(listOf(4L), ids(ExpenseFilter(minMinor = 1000, maxMinor = 1000)))
        assertEquals(emptyList(), ids(ExpenseFilter(minMinor = 5000)))
    }

    @Test
    fun aPendingExpenseHasNoAmountSoARangeLeavesItOut() {
        assertEquals(listOf(1L, 2L, 3L, 4L), ids(ExpenseFilter()))
        assertEquals(listOf(1L, 2L, 4L), ids(ExpenseFilter(minMinor = 1)))
        assertEquals(listOf(1L, 2L, 4L), ids(ExpenseFilter(maxMinor = Long.MAX_VALUE)))
    }

    @Test
    fun filtersByCategoryTagAndReceiptCurrency() {
        assertEquals(listOf(1L), ids(ExpenseFilter(category = "Meals")))
        assertEquals(listOf(1L), ids(ExpenseFilter(category = "meals")))
        assertEquals(listOf(1L, 3L), ids(ExpenseFilter(tag = "Work")))
        assertEquals(listOf(3L, 4L), ids(ExpenseFilter(tag = "trip")))
        assertEquals(listOf(1L, 4L), ids(ExpenseFilter(currency = "EUR")))
        assertEquals(listOf(2L), ids(ExpenseFilter(currency = "CHF")))
        assertEquals(emptyList(), ids(ExpenseFilter(category = "Transport")))
        assertEquals(emptyList(), ids(ExpenseFilter(tag = "Home")))
    }

    @Test
    fun filtersByWhereTheReimbursementStands() {
        val expenses = listOf(
            SearchableExpense(lunch, Reimbursement.NOT_REIMBURSED),
            SearchableExpense(taxi, Reimbursement.NOT_SUBMITTED),
            SearchableExpense(hotel, Reimbursement.SUBMITTED),
            // Paid by the account, so it has no state.
            SearchableExpense(shared),
        )
        fun found(state: Reimbursement?) = search(expenses, ExpenseFilter(reimbursement = state), "EUR").expenses.map { it.id }
        assertEquals(listOf(1L, 2L, 3L, 4L), found(null))
        assertEquals(listOf(1L), found(Reimbursement.NOT_REIMBURSED))
        assertEquals(listOf(2L), found(Reimbursement.NOT_SUBMITTED))
        assertEquals(listOf(3L), found(Reimbursement.SUBMITTED))
        assertEquals(emptyList(), found(Reimbursement.PAID_BACK))
    }

    @Test
    fun filtersByWhoIsOwed() {
        val expenses = listOf(
            SearchableExpense(lunch, Reimbursement.NOT_SUBMITTED, owedTo = 1),
            SearchableExpense(taxi, Reimbursement.SUBMITTED, owedTo = 2),
            // One person owes another, so the account's side has no state.
            SearchableExpense(hotel, owedTo = 2),
            SearchableExpense(shared),
        )
        fun found(filter: ExpenseFilter) = search(expenses, filter, "EUR").expenses.map { it.id }
        assertEquals(listOf(2L, 3L), found(ExpenseFilter(owedTo = 2)))
        assertEquals(listOf(1L), found(ExpenseFilter(owedTo = 1)))
        assertEquals(emptyList(), found(ExpenseFilter(owedTo = 3)))
        assertEquals(1, ExpenseFilter(owedTo = 2).count)
        assertEquals(ExpenseFilter(), ExpenseFilter(owedTo = 2).withoutFilters())
    }

    @Test
    fun leavesHiddenExpensesOutUnlessTheFilterAsksForThem() {
        val removed = expense(5, "2026-12-02", 500, pages = listOf(PhotoPage("e.jpg", ocr, removed = true)))
        val expenses = listOf(SearchableExpense(lunch, Reimbursement.PAID_BACK), SearchableExpense(taxi), SearchableExpense(removed, Reimbursement.HIDDEN))
        fun found(filter: ExpenseFilter) = search(expenses, filter, "EUR")

        assertEquals(listOf(1L, 2L), found(ExpenseFilter()).expenses.map { it.id })
        assertEquals(3350L, found(ExpenseFilter()).totalMinor)
        assertEquals(listOf(1L), found(ExpenseFilter(reimbursement = Reimbursement.PAID_BACK)).expenses.map { it.id })
        assertEquals(listOf(5L), found(ExpenseFilter(reimbursement = Reimbursement.HIDDEN)).expenses.map { it.id })
        // The text read from a page stays when its photo is removed.
        assertEquals(listOf(5L), found(ExpenseFilter("spiegelei", reimbursement = Reimbursement.HIDDEN)).expenses.map { it.id })
    }

    @Test
    fun combinesTheFiltersAndTheSearch() {
        val november = ExpenseFilter(from = LocalDate.of(2026, 11, 1), to = LocalDate.of(2026, 11, 30))
        assertEquals(listOf(1L, 3L), ids(november.copy(tag = "Work")))
        assertEquals(listOf(3L), ids(november.copy(tag = "Work", category = "Lodging")))
        assertEquals(listOf(1L), ids(november.copy(tag = "Work", minMinor = 1000)))
        assertEquals(listOf(1L), ids(november.copy(tag = "Work", currency = "EUR", query = "ärzte")))
        assertEquals(emptyList(), ids(november.copy(tag = "Work", currency = "EUR", query = "bellevue")))
    }

    @Test
    fun totalsWhatIsShownAsTheReportCountsIt() {
        val result = find(ExpenseFilter())
        assertEquals(4, result.expenses.size)
        assertEquals(1250L + 2100 + 1000, result.totalMinor)
        assertEquals(1, result.pendingCount)
        val tagged = find(ExpenseFilter(tag = "Work"))
        assertEquals(listOf(1L, 3L), tagged.expenses.map { it.id })
        assertEquals(1250L, tagged.totalMinor)
        assertEquals(1, tagged.pendingCount)
        val none = find(ExpenseFilter(query = "nothing like this"))
        assertEquals(0, none.expenses.size)
        assertEquals(0L, none.totalMinor)
        assertEquals(0, none.pendingCount)
    }

    @Test
    fun theTotalIsTheReportsForTheSameExpenses() {
        val period = ReportPeriod.Custom(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))
        for (tag in listOf(null, "Work", "trip", "Trip")) {
            val report = buildReport("Travel", "EUR", period, all, tag)
            val result = find(ExpenseFilter(tag = tag))
            assertEquals(report.rows.size, result.expenses.size, "rows for $tag")
            assertEquals(report.totalMinor, result.totalMinor, "total for $tag")
            assertEquals(report.pendingCount, result.pendingCount, "pending for $tag")
        }
    }

    @Test
    fun countsTheFiltersButNotTheSearch() {
        assertEquals(0, ExpenseFilter(query = "x").count)
        assertEquals(1, ExpenseFilter(from = LocalDate.of(2026, 11, 1), to = LocalDate.of(2026, 11, 30)).count)
        assertEquals(1, ExpenseFilter(maxMinor = 5).count)
        val everything = ExpenseFilter("x", LocalDate.MIN, null, 1, 2, "Meals", "Work", "EUR", Reimbursement.PAID_BACK)
        assertEquals(6, everything.count)
        assertEquals(ExpenseFilter(query = "x"), everything.withoutFilters())
    }

    @Test
    fun survivesBeingSavedAndRestored() {
        val filter = ExpenseFilter("ärzte", LocalDate.of(2026, 11, 1), null, 100, 5000, "Meals", "Work", "CHF", Reimbursement.SUBMITTED, owedTo = 2)
        val bytes = ByteArrayOutputStream().also { ObjectOutputStream(it).use { out -> out.writeObject(filter) } }.toByteArray()
        assertEquals(filter, ObjectInputStream(ByteArrayInputStream(bytes)).readObject())
    }
}
