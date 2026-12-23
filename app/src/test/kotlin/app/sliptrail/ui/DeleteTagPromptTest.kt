package app.sliptrail.ui

import app.sliptrail.strings.english
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeleteTagPromptTest {
    @Test
    fun asksOnlyForTheNameWhileNoExpenseHasTheTag() {
        assertEquals("Delete Trip?" to null, deleteTagPrompt("Trip", 0).english())
    }

    @Test
    fun namesTheNumberOfExpensesThatAreLeftWithoutATag() {
        val (title, body) = deleteTagPrompt("Trip", 23).english()
        assertEquals("Delete Trip?", title)
        assertEquals("23 expenses have this tag. They are kept, without the tag.", body)
        assertTrue(deleteTagPrompt("Trip", 1).english().second!!.startsWith("1 expense has this tag. It is kept"))
    }
}
