package app.sliptrail.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals

class ReceiptDrawingTest {
    @Test
    fun aDoubleSizeRowDrawsItsGapsInDoubleSizeToo() {
        val (label, amount) = drawReceipt(listOf("^TOTAL    7.50"), 0.0, 1)
        // Four spaces of 14 pixels each, twice as wide, and a jitter of up to 2 pixels on either box.
        assertEquals(112.0, (amount.box.left - label.box.right).toDouble(), 4.0)
    }
}
