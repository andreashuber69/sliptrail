package app.sliptrail.ui

import app.sliptrail.core.Share
import app.sliptrail.data.Expense
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HasChangesTest {
    private val saved = Expense(
        id = 7, accountId = 1, date = LocalDate.of(2026, 11, 28), time = LocalTime.of(14, 5), amountMinor = 1250, currency = "CHF",
        share = Share.parse("1/2")!!, rate = BigDecimal("1.0710"), comment = "Lunch", merchant = "Café Ö", categoryId = 3,
    )

    private fun changes(
        expense: Expense = saved,
        date: LocalDate = LocalDate.of(2026, 11, 28),
        time: LocalTime? = LocalTime.of(14, 5),
        amount: String = "12.50",
        currency: String = "CHF",
        share: Share? = Share.parse("1/2"),
        comment: String = "Lunch",
        rateField: String = "",
        merchant: String = "Café Ö",
        categoryId: Long? = 3,
    ) = hasChanges(expense, date, time, amount, currency, share, comment, rateField, merchant, categoryId)

    @Test
    fun theFormAsItWasOpenedHasNoChanges() {
        assertFalse(changes())
    }

    @Test
    fun anEditedFieldIsAChange() {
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
        assertTrue(changes(merchant = "Café"))
        assertTrue(changes(merchant = ""))
        assertTrue(changes(categoryId = 4))
        assertTrue(changes(categoryId = null))
    }

    @Test
    fun aCategoryIsAChangeOnAnExpenseWithoutOne() {
        val plain = saved.copy(merchant = "", categoryId = null)
        assertFalse(changes(plain, merchant = "", categoryId = null))
        assertTrue(changes(plain, merchant = "", categoryId = 3))
        assertTrue(changes(plain, merchant = "Shop", categoryId = null))
    }

    @Test
    fun theSameValueTypedAnotherWayIsNoChange() {
        assertFalse(changes(amount = "12.5"))
        assertFalse(changes(amount = "12,50"))
        assertFalse(changes(share = Share.parse("2/4")))
        assertFalse(changes(comment = "  Lunch "))
        assertFalse(changes(merchant = " Café Ö  "))
    }

    @Test
    fun aPickedCategoryStaysAndTheDefaultAppliesOtherwise() {
        assertEquals(5L, categoryAfterLookup(picked = true, current = 5, default = 6))
        assertNull(categoryAfterLookup(picked = true, current = null, default = 6))
        assertEquals(6L, categoryAfterLookup(picked = false, current = 5, default = 6))
        // The new merchant's latest expense has none: the earlier merchant's default goes.
        assertNull(categoryAfterLookup(picked = false, current = 5, default = null))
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
