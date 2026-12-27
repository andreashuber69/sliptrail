package app.sliptrail.core.parser

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

/**
 * The receipt's printed rows, top to bottom, each row's lines left to right, how tall each line's text is, and the
 * photo's [tilt]: the lines' median angle in degrees, clockwise positive.
 */
internal class Layout(val rows: List<List<OcrLine>>, private val heights: Map<OcrLine, Double>, val tilt: Double) {
    /** The height of [line]'s text in image pixels, solved from its box and the tilt of the photo. */
    fun textHeight(line: OcrLine) = heights.getValue(line)

    private val slope = tan(Math.toRadians(tilt))

    /** Where [line]'s left end is across the receipt with the tilt taken out, near enough to tell its columns apart. */
    fun left(line: OcrLine) = line.box.left + slope * line.box.centerY

    /** Where the middle of [line] is down the receipt with the tilt taken out. */
    fun middle(line: OcrLine) = line.box.centerY - slope * line.box.centerX
}

/**
 * Groups lines into the receipt's printed rows, top to bottom, each row's lines left to right.
 *
 * ML Kit's line order says nothing about reading order, so rows come from positions alone. A
 * photo is rarely straight: positions are first rotated back by the lines' median angle, so that a
 * label and its amount at the far right still share a row.
 */
internal fun layoutRows(lines: List<OcrLine>): Layout {
    val visible = lines.filter { it.text.isNotBlank() }
    if (visible.isEmpty()) return Layout(emptyList(), emptyMap(), 0.0)

    val tilt = median(visible.map { it.angle.toDouble() })
    val radians = Math.toRadians(tilt)
    val slope = tan(radians)
    val s = abs(sin(radians))
    val c = cos(radians)
    val cos2 = c * c - s * s
    val minHeight = 0.3 * median(visible.map { it.box.height.toDouble() })

    // A rotated line's axis-aligned box is taller than its text: H = w·sin + h·cos, W = w·cos + h·sin.
    // Solving for h gets noisier as the tilt nears 45°, but the box's own height is far worse: it
    // merges neighboring rows, as on a receipt photographed at 33°.
    fun textHeight(box: Box): Double {
        if (cos2 < 0.2) return box.height.toDouble()
        return max((box.height * c - box.width * s) / cos2, minHeight)
    }

    class Placed(val line: OcrLine, val y: Double, val height: Double) {
        val x = line.box.centerX + slope * line.box.centerY
    }

    val placed = visible
        .map { Placed(it, it.box.centerY - slope * it.box.centerX, textHeight(it.box)) }
        .sortedBy { it.y }

    val rows = mutableListOf<MutableList<Placed>>()
    for (line in placed) {
        val row = rows.lastOrNull()
        val y = row?.map { it.y }?.average()
        val height = row?.map { it.height }?.average()
        if (row != null && y != null && height != null && sharesRow(y, height, line.y, line.height)) {
            row += line
        } else {
            rows += mutableListOf(line)
        }
    }
    return Layout(rows.map { row -> row.sortedBy { it.x }.map { it.line } }, placed.associate { it.line to it.height }, tilt)
}

/** Two vertical spans share a row if they overlap by at least half the smaller one's height. */
private fun sharesRow(y1: Double, h1: Double, y2: Double, h2: Double): Boolean {
    val overlap = min(y1 + h1 / 2, y2 + h2 / 2) - max(y1 - h1 / 2, y2 - h2 / 2)
    return overlap >= 0.5 * min(h1, h2)
}

internal fun median(values: List<Double>): Double {
    val sorted = values.sorted()
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
}
