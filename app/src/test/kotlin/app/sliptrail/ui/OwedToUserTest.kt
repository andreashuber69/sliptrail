package app.sliptrail.ui

import app.sliptrail.data.Account
import app.sliptrail.data.Expense
import app.sliptrail.data.PaidExpense
import app.sliptrail.data.Payback
import app.sliptrail.data.Tracking
import app.sliptrail.data.USER_ID
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OwedToUserTest {
    private val work = Account(1, "Work", "CHF", Tracking.USER_PAYS)

    private fun expense(amountMinor: Long, accountId: Long = 1, currency: String = "CHF", paidById: Long? = USER_ID, paybacks: List<Payback> = emptyList()) = PaidExpense(
        Expense(accountId = accountId, date = LocalDate.of(2026, 12, 17), amountMinor = amountMinor, currency = currency, paidById = paidById),
        paybacks,
        null,
    )

    @Test
    fun addsUpWhatTheAccountOwesTheUser() {
        val owed = owedToUser(work, listOf(expense(1250), expense(600), expense(9999, accountId = 2)))!!
        assertEquals(1850L, owed.totalMinor)
        assertEquals(0, owed.pendingCount)
    }

    @Test
    fun leavesOutAPendingRateFromTheTotalAndCountsIt() {
        val owed = owedToUser(work, listOf(expense(1250), expense(1800, currency = "EUR")))!!
        assertEquals(1250L, owed.totalMinor)
        assertEquals(1, owed.pendingCount)
    }

    @Test
    fun isNothingWithoutADebtOfTheAccountToTheUser() {
        val paidBack = Payback(id = 1, accountId = 1, date = LocalDate.of(2026, 12, 20), fromId = null, toId = USER_ID, totalMinor = 1250)
        assertNull(owedToUser(work, emptyList()))
        assertNull(owedToUser(work, listOf(expense(1250, paybacks = listOf(paidBack)))))
        // Somebody else's money is owed to them, not to the user.
        assertNull(owedToUser(work, listOf(expense(1250, paidById = 2))))
    }
}
