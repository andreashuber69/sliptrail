package ledger.receipt.core.outline

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class QuadTest {
    @Test
    fun sizesAFlattenedQuadByItsLongerSides() {
        val quad = Quad(Point(0.25, 0.0), Point(0.75, 0.0), Point(0.8, 1.0), Point(0.2, 1.0))
        assertEquals(240 to 300, quad.flatSize(400, 300))
    }

    @Test
    fun isNearWhenEveryCornerIsClose() {
        val quad = Quad(Point(0.2, 0.1), Point(0.8, 0.1), Point(0.8, 0.9), Point(0.2, 0.9))
        val moved = Quad(Point(0.25, 0.1), Point(0.8, 0.15), Point(0.8, 0.9), Point(0.2, 0.9))
        val far = Quad(Point(0.2, 0.1), Point(0.8, 0.1), Point(0.8, 0.9), Point(0.2, 0.5))
        assertTrue(quad.isNear(moved, 0.1))
        assertFalse(quad.isNear(moved, 0.04))
        assertFalse(quad.isNear(far, 0.1))
    }
}
