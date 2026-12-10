package ledger.receipt.core.parser

import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Turns a receipt drawn in monospace text into the lines ML Kit would return for a photo of it.
 *
 * Text separated by two or more spaces becomes separate lines, as ML Kit splits a label from its
 * amount. Lines come in ML Kit's block order rather than reading order: each run of rows' first
 * column (the labels), then the run of the columns to its right (the amounts). The page is rotated
 * by [angle] degrees, clockwise positive, and every box is jittered by a pixel or two.
 */
fun drawReceipt(rows: List<String>, angle: Double, seed: Int): List<OcrLine> {
    class Chunk(val row: Int, val column: Int, val text: String, val first: Boolean)

    val chunks = rows.flatMapIndexed { row, text ->
        Regex("\\S+(?: \\S+)*").findAll(text).mapIndexed { i, m -> Chunk(row, m.range.first, m.value, i == 0) }.toList()
    }

    // Runs of consecutive rows that have a chunk of the same kind (first column or the rest).
    val blocks = listOf(true, false).flatMap { first ->
        val kind = chunks.filter { it.first == first }
        kind.map { it.row }.distinct().sorted().fold(mutableListOf<MutableList<Int>>()) { runs, row ->
            if (runs.isNotEmpty() && runs.last().last() == row - 1) runs.last() += row else runs += mutableListOf(row)
            runs
        }.map { run -> Triple(run.first(), first, kind.filter { it.row in run }) }
    }.sortedWith(compareBy({ it.first }, { !it.second }))

    val random = Random(seed)
    val radians = Math.toRadians(angle)
    val centerX = 40 + 20 * CHAR_WIDTH
    val centerY = 40 + rows.size * ROW_PITCH / 2

    fun rotate(x: Int, y: Int): Pair<Double, Double> {
        val dx = (x - centerX).toDouble()
        val dy = (y - centerY).toDouble()
        return centerX + dx * cos(radians) - dy * sin(radians) to centerY + dx * sin(radians) + dy * cos(radians)
    }

    return blocks.flatMap { it.third }.map { chunk ->
        val left = 40 + chunk.column * CHAR_WIDTH
        val top = 40 + chunk.row * ROW_PITCH
        val corners = listOf(
            rotate(left, top),
            rotate(left + chunk.text.length * CHAR_WIDTH, top),
            rotate(left, top + TEXT_HEIGHT),
            rotate(left + chunk.text.length * CHAR_WIDTH, top + TEXT_HEIGHT),
        )
        fun jitter(value: Double) = value.roundToInt() + random.nextInt(-2, 3)
        OcrLine(
            chunk.text,
            Box(
                jitter(corners.minOf { it.first }),
                jitter(corners.minOf { it.second }),
                jitter(corners.maxOf { it.first }),
                jitter(corners.maxOf { it.second }),
            ),
            (angle + random.nextDouble(-0.3, 0.3)).toFloat(),
        )
    }
}

private const val CHAR_WIDTH = 14
private const val ROW_PITCH = 44
private const val TEXT_HEIGHT = 30
