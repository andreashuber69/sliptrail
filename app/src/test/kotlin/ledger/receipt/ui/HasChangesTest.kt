package ledger.receipt.ui

import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import ledger.receipt.core.Share
import ledger.receipt.data.Expense
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HasChangesTest {
    private val saved = Expense(
        id = 7, accountId = 1, date = LocalDate.of(2026, 11, 28), time = LocalTime.of(14, 5), amountMinor = 1250, currency = "CHF",
        share = Share.parse("1/2")!!, rate = BigDecimal("1.0710"), comment = "Lunch",
    )

    private fun changes(
        expense: Expense = saved,
        accountId: Long = 1,
        date: LocalDate = LocalDate.of(2026, 11, 28),
        time: LocalTime? = LocalTime.of(14, 5),
        amount: String = "12.50",
        currency: String = "CHF",
        share: Share? = Share.parse("1/2"),
        comment: String = "Lunch",
        rateField: String = "",
    ) = hasChanges(expense, accountId, date, time, amount, currency, share, comment, rateField)

    @Test
    fun theFormAsItWasOpenedHasNoChanges() {
        assertFalse(changes())
    }

    @Test
    fun anEditedFieldIsAChange() {
        assertTrue(changes(accountId = 2))
        assertTrue(changes(date = LocalDate.of(2026, 11, 29)))
        assertTrue(changes(time = LocalTime.of(14, 6)))
        assertTrue(changes(time = null))
        assertTrue(changes(amount = "12.60"))
        assertTrue(changes(amount = "abc"))
        assertTrue(changes(amount = ""))
        assertTrue(changes(currency = "EUR"))
        assertTrue(changes(share = Share.ALL))
        assertTrue(changes(share = null))
        assertTrue(changes(comment = "Dinner"))
        assertTrue(changes(comment = ""))
    }

    @Test
    fun theSameValueTypedAnotherWayIsNoChange() {
        assertFalse(changes(amount = "12.5"))
        assertFalse(changes(amount = "12,50"))
        assertFalse(changes(share = Share.parse("2/4")))
        assertFalse(changes(comment = "  Lunch "))
    }

    @Test
    fun aTypedRateIsAChangeUnlessItIsTheSavedTypedRate() {
        // The saved rate was fetched: the empty field stands for it.
        assertTrue(changes(rateField = "1.0710"))
        assertTrue(changes(rateField = "abc"))
        val typed = saved.copy(rateManual = true)
        assertFalse(changes(typed, rateField = "1.071"))
        assertFalse(changes(typed, rateField = "1.0710"))
        assertTrue(changes(typed, rateField = "1.08"))
        assertTrue(changes(typed, rateField = ""))
        assertTrue(changes(typed, rateField = "abc"))
    }
}
