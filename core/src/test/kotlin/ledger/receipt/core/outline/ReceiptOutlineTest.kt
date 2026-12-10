package ledger.receipt.core.outline

import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReceiptOutlineTest {
    private fun assertCorners(expected: List<Point>, quad: Quad?, width: Int = 160, height: Int = 120, tolerance: Double = 0.07) {
        assertNotNull(quad, "no outline found")
        for ((want, got) in expected.zip(quad.corners)) {
            val distance = hypot(want.x / width - got.x, want.y / height - got.y)
            assertTrue(distance <= tolerance, "corner $got is $distance away from $want")
        }
    }

    @Test
    fun findsAnUprightReceipt() {
        val receipt = rectangle(50.0, 10.0, 110.0, 110.0)
        assertCorners(receipt, findReceipt(scene(listOf(receipt))))
    }

    @Test
    fun findsATiltedReceiptWithPerspective() {
        val receipt = listOf(Point(52.0, 8.0), Point(112.0, 18.0), Point(104.0, 112.0), Point(44.0, 102.0))
        assertCorners(receipt, findReceipt(scene(listOf(receipt))))
    }

    @Test
    fun findsATurnedReceipt() {
        val receipt = rectangle(55.0, 15.0, 105.0, 105.0).turned(25.0)
        assertCorners(receipt, findReceipt(scene(listOf(receipt))))
    }

    @Test
    fun keepsAReceiptWhosePrintAndBarcodeCutIntoThePaper() {
        val receipt = rectangle(40.0, 12.0, 120.0, 108.0)
        assertCorners(receipt, findReceipt(scene(listOf(receipt), print = true)))
    }

    @Test
    fun cutsAReceiptThatIsLongerThanThePictureAtItsEdge() {
        val quad = findReceipt(scene(listOf(rectangle(50.0, -40.0, 110.0, 170.0))))
        assertNotNull(quad)
        assertTrue(quad.topLeft.y <= 0.02 && quad.topRight.y <= 0.02, "top at ${quad.topLeft}")
        assertTrue(quad.bottomLeft.y >= 0.98 && quad.bottomRight.y >= 0.98, "bottom at ${quad.bottomLeft}")
        assertEquals(50.0 / 160, quad.topLeft.x, 0.05)
        assertEquals(110.0 / 160, quad.topRight.x, 0.05)
    }

    @Test
    fun findsNothingOnABareTable() {
        assertNull(findReceipt(scene(emptyList())))
    }

    @Test
    fun findsNothingWhenThePaperBlendsIntoTheTable() {
        assertNull(findReceipt(scene(listOf(rectangle(50.0, 10.0, 110.0, 110.0)), paper = 85)))
    }

    @Test
    fun ignoresBrightSpecks() {
        assertNull(findReceipt(scene(listOf(rectangle(20.0, 20.0, 40.0, 40.0), rectangle(100.0, 70.0, 118.0, 88.0)))))
    }

    @Test
    fun ignoresBrightAreasThatAreNotFourSided() {
        val triangle = listOf(Point(30.0, 10.0), Point(130.0, 110.0), Point(30.0, 110.0))
        assertNull(findReceipt(scene(listOf(triangle))))
    }

    @Test
    fun prefersTheReceiptAtTheCenterOverALargerOneInTheCorner() {
        val corner = rectangle(0.0, 0.0, 50.0, 100.0)
        val middle = rectangle(75.0, 30.0, 125.0, 95.0)
        assertCorners(middle, findReceipt(scene(listOf(corner, middle))))
    }

    @Test
    fun worksAtAHigherResolution() {
        val receipt = rectangle(100.0, 20.0, 220.0, 220.0).turned(10.0)
        assertCorners(receipt, findReceipt(scene(listOf(receipt), width = 320, height = 240)), 320, 240)
    }
}
