package ledger.receipt.core.outline

import java.nio.ByteBuffer
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertSame

class LumaTest {
    private val picture = Luma(3, 2, intArrayOf(1, 2, 3, 4, 5, 6))

    @Test
    fun turnsClockwise() {
        val quarter = picture.rotated(90)
        assertEquals(2 to 3, quarter.width to quarter.height)
        assertContentEquals(intArrayOf(4, 1, 5, 2, 6, 3), quarter.values)
        assertContentEquals(intArrayOf(6, 5, 4, 3, 2, 1), picture.rotated(180).values)
        assertContentEquals(intArrayOf(3, 6, 2, 5, 1, 4), picture.rotated(270).values)
        assertContentEquals(intArrayOf(3, 6, 2, 5, 1, 4), picture.rotated(-90).values)
        assertSame(picture, picture.rotated(0))
    }

    @Test
    fun averagesBlocksOfAPlaneWithPadding() {
        val plane = ByteBuffer.wrap(byteArrayOf(10, 20, 30, 40, 99, 99, 30, 40, 50, 60, 99, 99))
        val luma = Luma.ofPlane(plane, width = 4, height = 2, rowStride = 6, pixelStride = 1, maxEdge = 2)
        assertEquals(2 to 1, luma.width to luma.height)
        assertContentEquals(intArrayOf(25, 45), luma.values)
    }

    @Test
    fun readsPlanesWithInterleavedBytesAsUnsigned() {
        val plane = ByteBuffer.wrap(byteArrayOf(200.toByte(), 0, 250.toByte(), 0, 200.toByte(), 0, 250.toByte(), 0))
        val luma = Luma.ofPlane(plane, width = 2, height = 2, rowStride = 4, pixelStride = 2, maxEdge = 1)
        assertContentEquals(intArrayOf(225), luma.values.take(1).toIntArray())
    }

    @Test
    fun weighsGreenMostWhenReadingColors() {
        val luma = Luma.ofArgb(intArrayOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(), 0xFFFFFFFF.toInt()), 2, 2)
        assertContentEquals(intArrayOf(76, 149, 28, 255), luma.values)
    }
}
