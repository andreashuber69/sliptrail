package ledger.receipt.ui

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeHintTest {
    @Test
    fun aSavedExpenseWithoutChangesCanBeSwiped() {
        assertNull(swipeHint(paged = true, unsaved = false))
    }

    @Test
    fun aSavedExpenseWithChangesSaysWhySwipingIsOff() {
        assertTrue(swipeHint(paged = true, unsaved = true)!!.contains("unsaved changes"))
    }

    @Test
    fun aNewExpenseIsNeverSwipedWhateverItHas() {
        assertNotNull(swipeHint(paged = false, unsaved = false))
        assertNotNull(swipeHint(paged = false, unsaved = true))
        assertTrue(swipeHint(paged = false, unsaved = false)!!.contains("saved expenses"))
    }
}
