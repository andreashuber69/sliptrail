package app.sliptrail.ui

import app.sliptrail.core.payback.Debt
import app.sliptrail.data.USER_ID
import app.sliptrail.strings.english
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OwedNoteTest {
    private val names = mapOf(2L to "Mia", 3L to "Anna")

    private fun note(debt: Debt, accountName: String? = "Family") = owedNote(debt, accountName, names, "40.00 CHF")?.english()

    private fun title(debt: Debt) = debtTitle(debt, "Family", names)?.english()

    @Test
    fun namesWhoOwesWhom() {
        assertEquals("Family owes you 40.00 CHF", note(Debt(null, USER_ID)))
        assertEquals("Family owes Mia 40.00 CHF", note(Debt(null, 2)))
        assertEquals("You owe Mia 40.00 CHF", note(Debt(USER_ID, 2)))
        assertEquals("Mia owes you 40.00 CHF", note(Debt(2, USER_ID)))
        assertEquals("Anna owes Mia 40.00 CHF", note(Debt(3, 2)))
    }

    @Test
    fun leavesOutTheAccountThatIsNamedAbove() {
        assertEquals("Owes you 40.00 CHF", note(Debt(null, USER_ID), accountName = null))
        assertEquals("Owes Mia 40.00 CHF", note(Debt(null, 2), accountName = null))
        // Between people, the account is not part of the sentence anyway.
        assertEquals("You owe Mia 40.00 CHF", note(Debt(USER_ID, 2), accountName = null))
        assertEquals("Anna owes Mia 40.00 CHF", note(Debt(3, 2), accountName = null))
    }

    @Test
    fun titlesADebtWithoutItsAmount() {
        assertEquals("Family owes you", title(Debt(null, USER_ID)))
        assertEquals("Family owes Mia", title(Debt(null, 2)))
        assertEquals("You owe Mia", title(Debt(USER_ID, 2)))
        assertEquals("Anna owes you", title(Debt(3, USER_ID)))
        assertEquals("Anna owes Mia", title(Debt(3, 2)))
    }

    @Test
    fun saysNothingUntilThePeopleAreRead() {
        assertNull(note(Debt(null, 4)))
        assertNull(note(Debt(4, USER_ID)))
        assertNull(note(Debt(4, 2)))
        assertNull(title(Debt(2, 4)))
    }
}
