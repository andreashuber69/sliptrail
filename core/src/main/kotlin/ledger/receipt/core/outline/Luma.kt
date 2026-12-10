package ledger.receipt.core.outline

import java.nio.ByteBuffer

/** A grayscale picture: [values] row by row, each from 0 (black) to 255 (white). */
class Luma(val width: Int, val height: Int, val values: IntArray) {
    init {
        require(width > 0 && height > 0 && values.size == width * height) { "Not a $width x $height picture" }
    }

    /** This picture turned clockwise by [degrees], a multiple of 90. */
    fun rotated(degrees: Int): Luma {
        val turns = Math.floorMod(degrees / 90, 4)
        if (turns == 0) return this
        val out = IntArray(values.size)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val v = values[y * width + x]
                when (turns) {
                    1 -> out[x * height + (height - 1 - y)] = v
                    2 -> out[(height - 1 - y) * width + (width - 1 - x)] = v
                    else -> out[(width - 1 - x) * height + y] = v
                }
            }
        }
        return if (turns == 2) Luma(width, height, out) else Luma(height, width, out)
    }

    companion object {
        /**
         * The Y plane of a camera frame ([plane] with its strides), averaged in square blocks of the
         * smallest whole size that brings both sides to at most [maxEdge].
         */
        fun ofPlane(plane: ByteBuffer, width: Int, height: Int, rowStride: Int, pixelStride: Int, maxEdge: Int): Luma =
            averaged(width, height, maxEdge) { x, y -> plane.get(y * rowStride + x * pixelStride).toInt() and 0xFF }

        /** Colors from a bitmap's `getPixels` (ARGB), averaged like [ofPlane]. */
        fun ofArgb(pixels: IntArray, width: Int, height: Int, maxEdge: Int = maxOf(width, height)): Luma =
            averaged(width, height, maxEdge) { x, y ->
                val c = pixels[y * width + x]
                (77 * (c shr 16 and 0xFF) + 150 * (c shr 8 and 0xFF) + 29 * (c and 0xFF)) shr 8
            }

        private inline fun averaged(width: Int, height: Int, maxEdge: Int, sample: (Int, Int) -> Int): Luma {
            val block = maxOf(1, (maxOf(width, height) + maxEdge - 1) / maxEdge)
            val w = width / block
            val h = height / block
            val out = IntArray(w * h)
            for (y in 0 until h) {
                for (x in 0 until w) {
                    var sum = 0
                    for (dy in 0 until block) for (dx in 0 until block) sum += sample(x * block + dx, y * block + dy)
                    out[y * w + x] = sum / (block * block)
                }
            }
            return Luma(w, h, out)
        }
    }
}
