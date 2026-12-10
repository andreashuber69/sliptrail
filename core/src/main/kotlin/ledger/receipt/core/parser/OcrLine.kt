package ledger.receipt.core.parser

/**
 * One line of recognized text, as ML Kit's `Text.Line` reports it: the text, its axis-aligned
 * bounding box in image pixels, and its rotation in degrees, clockwise positive.
 *
 * ML Kit returns lines out of reading order, on receipts often the labels column before the
 * amounts column, so the parser pairs labels and amounts by position, never by list order.
 */
data class OcrLine(val text: String, val box: Box, val angle: Float = 0f) {
    companion object {
        /**
         * Lines for text without positions, such as the OCR service's plain-text result: one line
         * per text line, stacked in the given order.
         */
        fun stack(text: String): List<OcrLine> =
            text.lines().mapIndexed { i, line -> OcrLine(line, Box(0, i * 20, 1000, i * 20 + 10)) }

        /**
         * Writes lines one per text line as `left top right bottom angle|text`, the form that test
         * fixtures and misread reports use.
         */
        fun format(lines: List<OcrLine>): String = lines.joinToString("\n") {
            with(it.box) { "$left $top $right $bottom ${it.angle}|${it.text}" }
        }

        /** Reads the lines that [format] wrote, skipping blank lines and lines starting with #. */
        fun parse(text: String): List<OcrLine> = text.lines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { line ->
                val bar = line.indexOf('|')
                require(bar > 0) { "Not an OCR line: $line" }
                val (left, top, right, bottom, angle) = line.substring(0, bar).trim().split(Regex(" +"))
                OcrLine(
                    line.substring(bar + 1),
                    Box(left.toInt(), top.toInt(), right.toInt(), bottom.toInt()),
                    angle.toFloat(),
                )
            }
    }
}

/** An axis-aligned rectangle in image pixels; y grows downwards. */
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
    val centerX get() = (left + right) / 2.0
    val centerY get() = (top + bottom) / 2.0
}
