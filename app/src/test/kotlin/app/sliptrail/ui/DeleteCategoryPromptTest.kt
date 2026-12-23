package app.sliptrail.ui

import app.sliptrail.strings.english
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeleteCategoryPromptTest {
    @Test
    fun asksOnlyForTheNameWhileNoExpenseHasTheCategory() {
        assertEquals("Delete Meals?" to null, deleteCategoryPrompt("Meals", 0).english())
    }

    @Test
    fun namesTheNumberOfExpensesThatAreLeftWithoutACategory() {
        val (title, body) = deleteCategoryPrompt("Meals", 23).english()
        assertEquals("Delete Meals?", title)
        assertEquals("23 expenses have this category. They are kept, without a category.", body)
        assertTrue(deleteCategoryPrompt("Meals", 1).english().second!!.startsWith("1 expense has this category. It is kept"))
    }
}
