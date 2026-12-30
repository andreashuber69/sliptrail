package app.sliptrail.ui

import app.sliptrail.core.payback.Debt
import app.sliptrail.data.USER_ID
import app.sliptrail.strings.english
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PaybackChoiceTest {
    private val names = mapOf(2L to "Mia", 3L to "Anna")
    private val others = listOf(2L, 3L)

    private fun after(debt: Debt, payer: Long?) = afterPayback(debt, payer, "Family", names)?.english()

    @Test
    fun theAccountOrAnyoneElseCanPayWhatTheAccountOwes() {
        assertEquals(listOf(null, USER_ID, 3L), payers(Debt(null, 2), others))
        assertEquals(listOf(null, 2L, 3L), payers(Debt(null, USER_ID), others))
    }

    @Test
    fun theAccountHasPaidAlreadyWhatAPersonOwes() {
        assertEquals(listOf(USER_ID, 3L), payers(Debt(USER_ID, 2), others))
        assertEquals(listOf(2L, 3L), payers(Debt(2, USER_ID), others))
    }

    @Test
    fun startsWithWhoeverOwesAndWithTheUserForWhatTheAccountOwesSomeoneElse() {
        assertNull(usualPayer(Debt(null, USER_ID)))
        assertEquals(USER_ID, usualPayer(Debt(null, 2)))
        assertEquals(USER_ID, usualPayer(Debt(USER_ID, 2)))
        assertEquals(3L, usualPayer(Debt(3, USER_ID)))
    }

    @Test
    fun saysWhatIsOwedAfterwards() {
        assertEquals("Family then owes you this amount.", after(Debt(null, 2), USER_ID))
        assertEquals("Family then owes Anna this amount.", after(Debt(null, 2), 3))
        assertEquals("These expenses are then settled.", after(Debt(null, 2), null))
        assertEquals("These expenses are then settled.", after(Debt(USER_ID, 2), USER_ID))
        assertEquals("Anna then owes you this amount.", after(Debt(3, 2), USER_ID))
        assertEquals("You then owe Anna this amount.", after(Debt(USER_ID, 2), 3))
    }
}
