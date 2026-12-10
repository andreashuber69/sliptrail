package ledger.receipt.core.outline

import kotlin.math.hypot

data class Point(val x: Double, val y: Double)

/** The four corners of a receipt, clockwise from the top left. */
class Quad(val topLeft: Point, val topRight: Point, val bottomRight: Point, val bottomLeft: Point) {
    val corners get() = listOf(topLeft, topRight, bottomRight, bottomLeft)

    /** Whether each corner is within [tolerance], as a fraction of the picture, of the same corner of [other]. */
    fun isNear(other: Quad, tolerance: Double) = corners.zip(other.corners).all { (a, b) -> hypot(a.x - b.x, a.y - b.y) <= tolerance }

    fun map(transform: (Point) -> Point) = Quad(transform(topLeft), transform(topRight), transform(bottomRight), transform(bottomLeft))

    /** The width and height that this quad has once it is flattened, if its corners are fractions of a [width] x [height] picture. */
    fun flatSize(width: Int, height: Int): Pair<Int, Int> {
        fun length(a: Point, b: Point) = hypot((a.x - b.x) * width, (a.y - b.y) * height)
        return maxOf(length(topLeft, topRight), length(bottomLeft, bottomRight)).toInt() to
            maxOf(length(topLeft, bottomLeft), length(topRight, bottomRight)).toInt()
    }
}
