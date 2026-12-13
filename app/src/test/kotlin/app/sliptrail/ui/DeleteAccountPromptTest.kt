package app.sliptrail.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeleteAccountPromptTest {
    @Test
    fun asksOnlyForTheNameWhileTheAccountIsEmpty() {
        assertEquals("Delete Cash?" to null, deleteAccountPrompt("Cash", 0))
    }

    @Test
    fun namesTheExpensesThatGoWithTheAccount() {
        val (title, body) = deleteAccountPrompt("Cash", 23)
        assertEquals("Delete Cash and its 23 expenses?", title)
        assertTrue(body!!.contains("This can't be undone"))
        assertTrue(body.contains("photos"))
    }

    @Test
    fun saysOneExpenseInTheSingular() {
        assertEquals("Delete Cash and its 1 expense?", deleteAccountPrompt("Cash", 1).first)
    }
}
