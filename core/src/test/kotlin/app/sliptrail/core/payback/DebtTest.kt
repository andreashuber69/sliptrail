package app.sliptrail.core.payback

import app.sliptrail.core.Share
import app.sliptrail.core.report.ReportExpense
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val ME = 1L
private const val SPOUSE = 2L
private const val CHILD = 3L

class DebtTest {
    private fun account(to: Long) = Transfer(null, to)

    @Test
    fun nothingIsOwedForWhatTheAccountPaid() {
        assertNull(debtOf(null, emptyList()))
    }

    @Test
    fun theAccountOwesWhoeverPaidUntilItPaysThem() {
        assertEquals(Debt(null, ME), debtOf(ME, emptyList()))
        assertNull(debtOf(ME, listOf(account(ME))))
    }

    @Test
    fun aParentWhoPaysTheChildBackIsOutOfPocketInstead() {
        assertEquals(Debt(null, CHILD), debtOf(CHILD, emptyList()))
        assertEquals(Debt(null, ME), debtOf(CHILD, listOf(Transfer(ME, CHILD))))
        assertNull(debtOf(CHILD, listOf(Transfer(ME, CHILD), account(ME))))
    }

    @Test
    fun anEmployeeWhoPaysTheSpouseFirstIsOwedByWork() {
        assertEquals(Debt(null, ME), debtOf(SPOUSE, listOf(Transfer(ME, SPOUSE))))
        assertNull(debtOf(SPOUSE, listOf(Transfer(ME, SPOUSE), account(ME))))
    }

    @Test
    fun anEmployeeWhoIsPaidFirstOwesTheSpouse() {
        assertEquals(Debt(ME, SPOUSE), debtOf(SPOUSE, listOf(account(ME))))
        assertNull(debtOf(SPOUSE, listOf(account(ME), Transfer(ME, SPOUSE))))
    }

    @Test
    fun anotherPersonCanStepInWhileTheEmployeeHoldsTheMoney() {
        val paybacks = listOf(account(ME), Transfer(CHILD, SPOUSE))
        assertEquals(Debt(ME, CHILD), debtOf(SPOUSE, paybacks))
        assertNull(debtOf(SPOUSE, paybacks + Transfer(ME, CHILD)))
    }

    @Test
    fun takingBackWhatTheAccountPaidLeavesTheRestRight() {
        // The report is set back to open after the employee paid the spouse.
        assertEquals(Debt(null, ME), debtOf(SPOUSE, listOf(Transfer(ME, SPOUSE))))
        assertEquals(Debt(null, CHILD), debtOf(SPOUSE, listOf(Transfer(CHILD, SPOUSE))))
        // And is paid again, now after that.
        assertEquals(Debt(ME, CHILD), debtOf(SPOUSE, listOf(Transfer(CHILD, SPOUSE), account(ME))))
    }

    @Test
    fun everyoneIsEvenOnceNothingIsOwed() {
        // Each person's money: out by what they paid, in by what they got. Along every way of three paybacks, the one who
        // is out of pocket is short of the expense, the one who owes has it, and everyone else is even.
        val people = listOf(ME, SPOUSE, CHILD)
        val transfers = (listOf<Long?>(null) + people).flatMap { from -> people.map { Transfer(from, it) } }.filter { it.from != it.to }
        var settled = 0
        fun follow(paidBy: Long, paybacks: List<Transfer>) {
            val debt = debtOf(paidBy, paybacks)
            val balance = people.associateWith { person -> paybacks.count { it.to == person } - paybacks.count { it.from == person } - if (person == paidBy) 1 else 0 }
            assertEquals(people.associateWith { if (it == debt?.to) -1 else if (it == debt?.from) 1 else 0 }, balance, "$paidBy $paybacks")
            assertEquals(debt?.byAccount ?: false, paybacks.none { it.from == null }, "$paidBy $paybacks")
            if (debt == null) settled++ else if (paybacks.size < 3) transfers.filter(debt::takes).forEach { follow(paidBy, paybacks + it) }
        }
        people.forEach { follow(it, emptyList()) }
        assertTrue(settled > 10, "$settled")
    }

    @Test
    fun aDebtTakesOnlyWhatPaysSomethingOfIt() {
        val byAccount = Debt(null, CHILD)
        assertTrue(byAccount.takes(account(CHILD)))
        assertTrue(byAccount.takes(account(ME)))
        assertTrue(byAccount.takes(Transfer(ME, CHILD)))
        assertFalse(byAccount.takes(Transfer(ME, SPOUSE)))
        assertFalse(byAccount.takes(Transfer(CHILD, CHILD)))
        val byMe = Debt(ME, CHILD)
        assertFalse(byMe.takes(account(CHILD)))
        assertTrue(byMe.takes(Transfer(ME, CHILD)))
        assertTrue(byMe.takes(Transfer(SPOUSE, CHILD)))
        assertFalse(byMe.takes(Transfer(CHILD, ME)))
    }

    @Test
    fun whatIsOwedIsAddedUpForEachDebtAsAReportCountsIt() {
        fun expense(id: Long, minor: Long, currency: String = "EUR", rate: String? = null, share: Share = Share.ALL) =
            ReportExpense(id, LocalDate.of(2026, 12, 1), null, minor, currency, rate?.let(::BigDecimal), false, "", share = share)

        val owed = owed(
            listOf(
                expense(1, 1000) to Debt(null, CHILD),
                expense(2, 500) to Debt(ME, SPOUSE),
                expense(3, 900, share = Share.of(1, 3)!!) to Debt(null, ME),
                expense(4, 100) to null,
                expense(5, 1000, "CHF", "1.05") to Debt(null, ME),
                expense(6, 1000, "CHF") to Debt(null, ME),
            ),
            "EUR",
        )

        assertEquals(listOf(Debt(null, ME), Debt(null, CHILD), Debt(ME, SPOUSE)), owed.map { it.debt })
        assertEquals(listOf(listOf(3L, 5L, 6L), listOf(1L), listOf(2L)), owed.map { it.expenses.map(ReportExpense::id) })
        assertEquals(listOf(1350L, 1000L, 500L), owed.map { it.totalMinor })
        assertEquals(listOf(1, 0, 0), owed.map { it.pendingCount })
        assertEquals(emptyList(), owed(emptyList(), "EUR"))
    }
}
