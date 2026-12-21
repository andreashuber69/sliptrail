package app.sliptrail.core.pdf

import app.sliptrail.core.parser.Box
import app.sliptrail.core.parser.OcrLine
import app.sliptrail.core.report.PhotoSize
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** A PDF page is drawn at about this many pixels per inch, as sharp as the report's photos on a page of their own. */
const val PDF_RENDER_DPI = 150f

private const val POINTS_PER_INCH = 72f

/** A text layer is taken for readable text only with at least this many letters and digits on the page. */
private const val MIN_READABLE = 20

/** … and at most this share of its characters odd: replacement characters, private-use glyphs, control characters. */
private const val MAX_ODD = 0.1

private val LINE_BREAKS = Regex("[\r\n]+")

/**
 * The size in pixels to draw a page of [widthPoints] by [heightPoints] points (1/72 inch) at: [PDF_RENDER_DPI], and
 * smaller where the longer edge would pass [maxEdge], as with a very long slip.
 */
fun renderSize(widthPoints: Int, heightPoints: Int, maxEdge: Int): PhotoSize {
    require(widthPoints > 0 && heightPoints > 0 && maxEdge > 0) { "A page of ${widthPoints}x$heightPoints points, edge $maxEdge" }
    val scale = minOf(PDF_RENDER_DPI / POINTS_PER_INCH, maxEdge.toFloat() / maxOf(widthPoints, heightPoints))
    return PhotoSize((widthPoints * scale).roundToInt().coerceAtLeast(1), (heightPoints * scale).roundToInt().coerceAtLeast(1))
}

/** Whether a file that starts with [header] is a PDF: Acrobat accepts junk before the `%PDF-` mark, within the first 1024 bytes. */
fun hasPdfHeader(header: ByteArray): Boolean = String(header, 0, minOf(header.size, 1024), Charsets.ISO_8859_1).contains("%PDF-")

/** How many of a PDF's [count] pages are read when [room] more pages fit into the receipt: the first ones. */
fun pagesToRead(count: Int, room: Int): Int = count.coerceIn(0, maxOf(room, 0))

/** A rectangle on a PDF page in points, measured from the page's top left corner, y downwards. */
class PageRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val valid get() = listOf(left, top, right, bottom).all { it.isFinite() } && right > left && bottom > top
}

/** A piece of a page's text layer, with the rectangles that it covers. */
class TextRun(val text: String, val bounds: List<PageRect>)

/**
 * The lines the parser reads for the page with the text layer [runs], in the pixels of the page drawn at [scale] pixels
 * per point across and [scaleY] down, or null if the layer cannot stand in for OCR: a run whose text and rectangles do not belong together
 * (one rectangle for each line of it, or for a single line one or more that make up its box), an empty rectangle, or text
 * that [looksLikeText] rejects. A partial reading would be worse than OCR, so one bad run gives up the page. A PDF may
 * hold text outside its page: the drawn image is [width] by [height] pixels, a line outside it is left out as the photo
 * does not show it, and a box reaching over its edge is cut off there. Android 15 gives the text of a page without any
 * rectangles: with one run lacking them the page has no positions, and its lines are stacked in the order of the layer,
 * as for [OcrLine.stack].
 */
fun textLayerLines(runs: List<TextRun>, scale: Float, scaleY: Float = scale, width: Int = Int.MAX_VALUE, height: Int = Int.MAX_VALUE): List<OcrLine>? {
    val texts = runs.map { run -> run to run.text.split(LINE_BREAKS).map { it.trim() }.filter { it.isNotEmpty() } }.filter { it.second.isNotEmpty() }
    if (texts.any { (run, _) -> run.bounds.isEmpty() }) {
        return OcrLine.stack(texts.flatMap { it.second }.joinToString("\n")).takeIf { looksLikeText(it) }
    }
    val lines = mutableListOf<OcrLine>()
    for ((run, lineTexts) in texts) {
        if (!run.bounds.all { it.valid }) return null
        val boxes = when {
            run.bounds.size == lineTexts.size -> run.bounds
            lineTexts.size == 1 -> listOf(
                PageRect(run.bounds.minOf { it.left }, run.bounds.minOf { it.top }, run.bounds.maxOf { it.right }, run.bounds.maxOf { it.bottom }),
            )
            else -> return null
        }
        lineTexts.zip(boxes) { text, rect ->
            val left = floor(rect.left * scale).toInt().coerceAtLeast(0)
            val top = floor(rect.top * scaleY).toInt().coerceAtLeast(0)
            val right = ceil(rect.right * scale).toInt().coerceAtMost(width)
            val bottom = ceil(rect.bottom * scaleY).toInt().coerceAtMost(height)
            if (right > left && bottom > top) lines += OcrLine(text, Box(left, top, right, bottom))
        }
    }
    return lines.takeIf { looksLikeText(it) }
}

/**
 * Whether [lines] read like text. A PDF whose fonts have no mapping to Unicode, or whose text layer is a leftover, gives
 * letters that are not the ones on the page: too few letters and digits, or too many replacement, private-use and control
 * characters, and the page is read by OCR instead.
 */
fun looksLikeText(lines: List<OcrLine>): Boolean {
    val characters = lines.flatMap { line -> line.text.filterNot { it.isWhitespace() }.toList() }
    val odd = characters.count { it == '\uFFFD' || Character.getType(it) in ODD_TYPES }
    return characters.count { it.isLetterOrDigit() } >= MIN_READABLE && odd <= MAX_ODD * characters.size
}

private val ODD_TYPES = setOf(Character.PRIVATE_USE, Character.CONTROL, Character.UNASSIGNED, Character.SURROGATE).map { it.toInt() }.toSet()
