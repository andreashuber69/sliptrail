package app.sliptrail.ui

import app.sliptrail.data.Account
import app.sliptrail.data.Tracking
import app.sliptrail.data.USER_ID
import app.sliptrail.strings.english
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PaidByNoteTest {
    private fun note(tracking: Tracking, paidById: Long?) = paidByNote(Account(1, "Work", "CHF", tracking), paidById, mapOf(2L to "Mia"))?.english()

    @Test
    fun namesNobodyWhileTrackingIsOff() {
        assertNull(note(Tracking.OFF, null))
        assertNull(note(Tracking.OFF, USER_ID))
    }

    @Test
    fun namesOnlyWhoDoesNotUsuallyPay() {
        assertNull(note(Tracking.USER_PAYS, USER_ID))
        assertEquals("paid by me", note(Tracking.ACCOUNT_PAYS, USER_ID))
    }

    @Test
    fun neverNamesTheAccount() {
        assertNull(note(Tracking.USER_PAYS, null))
        assertNull(note(Tracking.ACCOUNT_PAYS, null))
    }

    @Test
    fun namesAPersonByName() {
        assertEquals("paid by Mia", note(Tracking.USER_PAYS, 2))
        assertEquals("paid by Mia", note(Tracking.ACCOUNT_PAYS, 2))
        assertNull(note(Tracking.OFF, 2))
        // Not read yet.
        assertNull(note(Tracking.USER_PAYS, 3))
    }
}
