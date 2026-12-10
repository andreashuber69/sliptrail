package ledger.receipt.core.outline

import kotlin.test.Test
import kotlin.test.assertEquals

class QuadTest {
    @Test
    fun sizesAFlattenedQuadByItsLongerSides() {
        val quad = Quad(Point(0.25, 0.0), Point(0.75, 0.0), Point(0.8, 1.0), Point(0.2, 1.0))
        assertEquals(240 to 300, quad.flatSize(400, 300))
    }
}
