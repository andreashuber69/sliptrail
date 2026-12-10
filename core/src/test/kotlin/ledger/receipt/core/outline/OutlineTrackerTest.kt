package ledger.receipt.core.outline

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

class OutlineTrackerTest {
    private fun box(left: Double) = Quad(Point(left, 0.1), Point(left + 0.4, 0.1), Point(left + 0.4, 0.9), Point(left, 0.9))

    @Test
    fun showsTheFirstOutlineAsFound() {
        val first = box(0.2)
        assertSame(first, OutlineTracker().update(first))
    }

    @Test
    fun followsSmallMovesPartOfTheWay() {
        val tracker = OutlineTracker()
        tracker.update(box(0.2))
        assertEquals(0.22, tracker.update(box(0.24))?.topLeft?.x ?: 0.0, 1e-9)
    }

    @Test
    fun jumpsToAnOutlineThatIsFarAway() {
        val tracker = OutlineTracker()
        tracker.update(box(0.1))
        val far = box(0.5)
        assertSame(far, tracker.update(far))
    }

    @Test
    fun bridgesAFewMissedFramesThenLetsGo() {
        val tracker = OutlineTracker()
        val first = box(0.2)
        tracker.update(first)
        repeat(4) { assertSame(first, tracker.update(null)) }
        assertNull(tracker.update(null))
        assertNotNull(tracker.update(box(0.2)))
    }
}
