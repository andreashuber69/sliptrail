package app.sliptrail.core.outline

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** How much lighter than its surroundings the receipt must be, on a 0 to 255 scale. */
private const val MIN_CONTRAST = 30

/** Even in perspective, a receipt's corners are neither sharper nor blunter than this (degrees), and a side is at least this share of the one opposite. */
private const val MIN_ANGLE = 40.0
private const val MAX_ANGLE = 140.0
private const val MIN_SIDE_RATIO = 0.3

/** The share of the picture that the outline may cover. */
private const val MIN_AREA = 0.06
private const val MAX_AREA = 0.98

/** The share of the outline that the lit area's convex hull must fill, or it isn't a receipt's shape. */
private const val MIN_FILL = 0.9

/** The outline is grown by this much of its size on every side, so that cropping doesn't clip the paper's edge. */
private const val MARGIN = 0.02

/**
 * Finds the receipt in [luma]: the largest area that is clearly lighter than its surroundings and has
 * the shape of a four-sided piece of paper, preferring the one at the center. Corners are fractions of
 * the picture's width and height. Null if there is no such area, for instance when a receipt lies on a
 * white table. An area that touches the picture's edge (a receipt longer than the picture) is cut off
 * there: the picture's edge becomes one of the outline's sides.
 */
fun findReceipt(luma: Luma): Quad? {
    val w = luma.width
    val h = luma.height
    val smooth = blur(luma)
    val threshold = otsu(smooth) ?: return null
    // Print and barcodes make dark holes and stripes in the paper, so the lit area is closed first.
    val lit = close(BooleanArray(w * h) { smooth[it] > threshold }, w, h, max(1, (max(w, h) / 80.0).roundToInt()))

    val center = Point(w / 2.0, h / 2.0)
    var best: List<Point>? = null
    var bestScore = 0.0
    for (area in areas(lit, w, h)) {
        val hull = hull(area)
        val quad = enclosingQuad(hull) ?: continue
        val share = polygonArea(quad) / (w * h)
        if (share !in MIN_AREA..MAX_AREA || polygonArea(hull) / polygonArea(quad) < MIN_FILL || !isPaperShaped(quad)) continue
        val score = share * if (contains(quad, center)) 1.0 else 0.5
        if (score > bestScore) {
            best = quad
            bestScore = score
        }
    }
    val corners = best ?: return null
    return clockwiseFromTopLeft(corners).map { Point((it.x / w).coerceIn(0.0, 1.0), (it.y / h).coerceIn(0.0, 1.0)) }.grown(MARGIN)
}

private fun Quad.grown(margin: Double): Quad {
    val cx = corners.sumOf { it.x } / 4
    val cy = corners.sumOf { it.y } / 4
    return map { Point((cx + (it.x - cx) * (1 + 2 * margin)).coerceIn(0.0, 1.0), (cy + (it.y - cy) * (1 + 2 * margin)).coerceIn(0.0, 1.0)) }
}

/** Sums over square windows in constant time. */
private class Integral(private val width: Int, private val height: Int, value: (Int) -> Int) {
    private val table = IntArray((width + 1) * (height + 1))

    init {
        for (y in 0 until height) {
            var row = 0
            for (x in 0 until width) {
                row += value(y * width + x)
                table[(y + 1) * (width + 1) + x + 1] = table[y * (width + 1) + x + 1] + row
            }
        }
    }

    private fun at(x: Int, y: Int) = table[y * (width + 1) + x]

    /** The sum over the window of [radius] pixels around (x, y), cut off at the picture's edges. */
    fun sum(x: Int, y: Int, radius: Int): Int {
        val x0 = max(0, x - radius)
        val y0 = max(0, y - radius)
        val x1 = minOf(width, x + radius + 1)
        val y1 = minOf(height, y + radius + 1)
        return at(x1, y1) - at(x0, y1) - at(x1, y0) + at(x0, y0)
    }

    /** How many pixels that window has. */
    fun count(x: Int, y: Int, radius: Int) = (minOf(width, x + radius + 1) - max(0, x - radius)) * (minOf(height, y + radius + 1) - max(0, y - radius))
}

/** Each pixel as the mean of the 3 x 3 around it, which blurs fine print into the paper. */
private fun blur(luma: Luma): IntArray {
    val sums = Integral(luma.width, luma.height) { luma.values[it] }
    return IntArray(luma.values.size) { sums.sum(it % luma.width, it / luma.width, 1) / sums.count(it % luma.width, it / luma.width, 1) }
}

/** The gray level that best splits dark from light, or null if the two sides are less than [MIN_CONTRAST] apart. */
private fun otsu(values: IntArray): Int? {
    val histogram = IntArray(256)
    for (v in values) histogram[v]++
    val total = values.size.toLong()
    val sumAll = histogram.indices.sumOf { it * histogram[it].toLong() }
    var darkCount = 0L
    var darkSum = 0L
    var best = -1.0
    var threshold = 0
    var contrast = 0.0
    for (level in 0..255) {
        darkCount += histogram[level]
        if (darkCount == 0L) continue
        val lightCount = total - darkCount
        if (lightCount == 0L) break
        darkSum += level * histogram[level].toLong()
        val darkMean = darkSum.toDouble() / darkCount
        val lightMean = (sumAll - darkSum).toDouble() / lightCount
        val spread = darkCount.toDouble() * lightCount * (lightMean - darkMean) * (lightMean - darkMean)
        if (spread > best) {
            best = spread
            threshold = level
            contrast = lightMean - darkMean
        }
    }
    return threshold.takeIf { contrast >= MIN_CONTRAST }
}

/** Fills the gaps up to twice [radius] wide: grows every lit pixel by [radius], then shrinks the result by as much. */
private fun close(lit: BooleanArray, w: Int, h: Int, radius: Int): BooleanArray {
    val grown = Integral(w, h) { if (lit[it]) 1 else 0 }.let { s -> BooleanArray(w * h) { s.sum(it % w, it / w, radius) > 0 } }
    // The picture's edge doesn't count as dark, so lit areas that touch it keep their size there.
    return Integral(w, h) { if (grown[it]) 1 else 0 }.let { s -> BooleanArray(w * h) { s.sum(it % w, it / w, radius) == s.count(it % w, it / w, radius) } }
}

/** The corner points of the pixels of every connected lit area that covers at least [MIN_AREA] of the picture. */
private fun areas(lit: BooleanArray, w: Int, h: Int): List<List<Point>> {
    val seen = BooleanArray(w * h)
    val stack = IntArray(w * h)
    val found = mutableListOf<List<Point>>()
    for (start in lit.indices) {
        if (!lit[start] || seen[start]) continue
        // Per row, how far left and right the area reaches: the hull of those is the hull of the area.
        val left = IntArray(h) { Int.MAX_VALUE }
        val right = IntArray(h) { -1 }
        var size = 0
        var top = 0
        seen[start] = true
        stack[top++] = start
        while (top > 0) {
            val p = stack[--top]
            val x = p % w
            val y = p / w
            size++
            left[y] = minOf(left[y], x)
            right[y] = max(right[y], x)
            for (n in intArrayOf(if (x > 0) p - 1 else -1, if (x < w - 1) p + 1 else -1, if (y > 0) p - w else -1, if (y < h - 1) p + w else -1)) {
                if (n >= 0 && lit[n] && !seen[n]) {
                    seen[n] = true
                    stack[top++] = n
                }
            }
        }
        if (size < MIN_AREA * w * h) continue
        found += (0 until h).filter { right[it] >= 0 }.flatMap {
            listOf(Point(left[it].toDouble(), it.toDouble()), Point(left[it].toDouble(), it + 1.0), Point(right[it] + 1.0, it.toDouble()), Point(right[it] + 1.0, it + 1.0))
        }
    }
    return found
}

private fun cross(o: Point, a: Point, b: Point) = (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)

/** The smallest convex polygon around [points] (Andrew's monotone chain). */
private fun hull(points: List<Point>): List<Point> {
    val sorted = points.distinct().sortedWith(compareBy({ it.x }, { it.y }))
    if (sorted.size < 3) return sorted
    val chain = mutableListOf<Point>()
    for (p in sorted) {
        while (chain.size >= 2 && cross(chain[chain.size - 2], chain.last(), p) <= 0) chain.removeAt(chain.lastIndex)
        chain += p
    }
    val lower = chain.size + 1
    for (p in sorted.asReversed().drop(1)) {
        while (chain.size >= lower && cross(chain[chain.size - 2], chain.last(), p) <= 0) chain.removeAt(chain.lastIndex)
        chain += p
    }
    return chain.dropLast(1)
}

private fun polygonArea(polygon: List<Point>): Double =
    abs(polygon.indices.sumOf { i -> polygon[i].x * polygon[(i + 1) % polygon.size].y - polygon[(i + 1) % polygon.size].x * polygon[i].y }) / 2

/**
 * The four-sided polygon around the convex [hull] that adds the least area: it drops the hull's sides
 * one by one, always the one whose neighbours meet closest to it, and lets those two neighbours meet.
 */
private fun enclosingQuad(hull: List<Point>): List<Point>? {
    var polygon = hull
    if (polygon.size < 4) return null
    while (polygon.size > 4) {
        val n = polygon.size
        var best: Point? = null
        var bestIndex = -1
        var bestCost = Double.MAX_VALUE
        for (i in 0 until n) {
            val a = polygon[(i + n - 1) % n]
            val b = polygon[i]
            val c = polygon[(i + 1) % n]
            val d = polygon[(i + 2) % n]
            // Where the line through a and b, past b, meets the line through d and c, past c.
            val ux = b.x - a.x
            val uy = b.y - a.y
            val vx = d.x - c.x
            val vy = d.y - c.y
            val det = ux * vy - uy * vx
            if (abs(det) < 1e-9) continue
            val ex = c.x - b.x
            val ey = c.y - b.y
            val s = (ex * vy - ey * vx) / det
            val t = (ux * ey - uy * ex) / det
            if (s < 0 || t < 0) continue
            val meet = Point(b.x + s * ux, b.y + s * uy)
            val cost = abs(cross(b, c, meet)) / 2
            if (cost < bestCost) {
                best = meet
                bestIndex = i
                bestCost = cost
            }
        }
        val meet = best ?: return null
        polygon = (0 until n - 2).map { polygon[(bestIndex + 2 + it) % n] } + meet
    }
    return polygon
}

private fun isPaperShaped(quad: List<Point>): Boolean {
    val corners = quad.indices.all { i ->
        val corner = quad[i]
        val before = quad[(i + 3) % 4]
        val after = quad[(i + 1) % 4]
        val dot = (before.x - corner.x) * (after.x - corner.x) + (before.y - corner.y) * (after.y - corner.y)
        Math.toDegrees(abs(atan2(cross(corner, before, after), dot))) in MIN_ANGLE..MAX_ANGLE
    }
    fun side(i: Int) = hypot(quad[i].x - quad[(i + 1) % 4].x, quad[i].y - quad[(i + 1) % 4].y)
    return corners && minOf(side(0), side(2)) >= MIN_SIDE_RATIO * max(side(0), side(2)) && minOf(side(1), side(3)) >= MIN_SIDE_RATIO * max(side(1), side(3))
}

private fun contains(polygon: List<Point>, p: Point): Boolean {
    val signs = polygon.indices.map { cross(polygon[it], polygon[(it + 1) % polygon.size], p) }
    return signs.all { it >= 0 } || signs.all { it <= 0 }
}

/** The corners of a four-sided polygon in the order top left, top right, bottom right, bottom left. */
private fun clockwiseFromTopLeft(quad: List<Point>): Quad {
    val first = quad.indices.minBy { quad[it].x + quad[it].y }
    val next = quad[(first + 1) % 4]
    val previous = quad[(first + 3) % 4]
    val forward = cross(quad[first], next, previous) > 0
    val step = if (forward) 1 else 3
    return Quad(quad[first], quad[(first + step) % 4], quad[(first + 2 * step) % 4], quad[(first + 3 * step) % 4])
}
