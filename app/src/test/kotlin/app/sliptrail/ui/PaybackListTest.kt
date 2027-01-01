package app.sliptrail.ui

import app.sliptrail.data.Expense
import app.sliptrail.data.PaidExpense
import app.sliptrail.data.Payback
import app.sliptrail.data.USER_ID
import app.sliptrail.strings.english
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PaybackListTest {
    private val names = mapOf(2L to "Mia", 3L to "Anna")

    private fun payback(id: Long, fromId: Long? = null, toId: Long = USER_ID, reportId: Long? = null) =
        Payback(id, 1, LocalDate.of(2026, 12, 20), fromId, toId, totalMinor = 0, reportId = reportId)

    private fun expense(vararg paybacks: Payback) =
        PaidExpense(Expense(accountId = 1, date = LocalDate.of(2026, 12, 1), amountMinor = 100, currency = "CHF", paidById = 2), paybacks.toList(), null)

    private fun note(fromId: Long?, toId: Long) = paybackNote(payback(1, fromId, toId), "Family", names)?.english()

    @Test
    fun saysWhoGaveWhomTheMoney() {
        assertEquals("Family paid you", note(null, USER_ID))
        assertEquals("Family paid Mia", note(null, 2))
        assertEquals("you paid Mia", note(USER_ID, 2))
        assertEquals("Mia paid you", note(2, USER_ID))
        assertEquals("Anna paid Mia", note(3, 2))
    }

    @Test
    fun saysNothingUntilThePeopleAreRead() {
        assertNull(note(null, 4))
        assertNull(note(4, USER_ID))
        assertNull(note(USER_ID, 4))
    }

    @Test
    fun onlyTheLatestPaybackOfEveryExpenseCanBeDeleted() {
        val first = payback(1)
        val second = payback(2)
        val both = payback(3)
        // The first is followed for one of its expenses, though not for the other.
        assertEquals(setOf(2L, 3L), deletable(listOf(both, second, first), listOf(expense(second, first), expense(first), expense(both))))
        assertEquals(setOf(3L), deletable(listOf(both, second, first), listOf(expense(first, second, both))))
    }

    @Test
    fun aPaybackWhoseExpensesAreGoneCanBeDeleted() {
        assertEquals(setOf(1L), deletable(listOf(payback(1)), emptyList()))
    }

    @Test
    fun theOneOfAReportIsSetBackToOpenInstead() {
        val reported = payback(1, reportId = 5)
        assertEquals(emptySet<Long>(), deletable(listOf(reported), listOf(expense(reported))))
    }
}
