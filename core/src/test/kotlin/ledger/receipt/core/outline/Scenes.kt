package ledger.receipt.core.outline

import java.util.Random
import kotlin.math.cos
import kotlin.math.sin

/** A [receipt] given by its corners in pixels. */
internal fun rectangle(left: Double, top: Double, right: Double, bottom: Double) =
    listOf(Point(left, top), Point(right, top), Point(right, bottom), Point(left, bottom))

internal fun List<Point>.turned(degrees: Double): List<Point> {
    val cx = sumOf { it.x } / size
    val cy = sumOf { it.y } / size
    val a = Math.toRadians(degrees)
    return map { Point(cx + (it.x - cx) * cos(a) - (it.y - cy) * sin(a), cy + (it.x - cx) * sin(a) + (it.y - cy) * cos(a)) }
}

private fun List<Point>.contains(x: Double, y: Double): Boolean {
    val signs = indices.map { i ->
        val a = this[i]
        val b = this[(i + 1) % size]
        (b.x - a.x) * (y - a.y) - (b.y - a.y) * (x - a.x)
    }
    return signs.all { it >= 0 } || signs.all { it <= 0 }
}

/**
 * A picture of light paper on a darker table with uneven light, noise, and optionally print and a
 * barcode band on the paper. [receipts] are polygons in pixels; they may reach beyond the picture.
 */
internal fun scene(
    receipts: List<List<Point>>,
    width: Int = 160,
    height: Int = 120,
    paper: Int = 225,
    table: Int = 70,
    print: Boolean = true,
    seed: Long = 1,
): Luma {
    val noise = Random(seed)
    val values = IntArray(width * height) { i ->
        val x = i % width
        val y = i / width
        val on = receipts.firstOrNull { it.contains(x + 0.5, y + 0.5) }
        var v = if (on == null) table + 30 * x / width else paper - 15 * y / height
        if (on != null && print) {
            val middle = on.sumOf { it.x } / on.size
            val reach = 0.2 * (on.maxOf { it.x } - on.minOf { it.x })
            val ink = y % 5 < 2 && (x * 7 + y * 3) % 4 < 2
            // A barcode: it never reaches the paper's edges, so the paper stays in one piece around it.
            val bar = y in 60..63 && x > middle - reach && x < middle + reach
            if (ink) v -= 90
            if (bar) v = 25
        }
        (v + noise.nextInt(17) - 8).coerceIn(0, 255)
    }
    return Luma(width, height, values)
}
