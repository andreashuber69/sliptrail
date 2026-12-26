package app.sliptrail.core.report

import app.sliptrail.core.parser.OcrLine
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * A receipt whose small print would be set smaller than this many points in the two-per-page layout gets a page of its
 * own. Register slips come out at 8 to 10 points there, which reads as well as on paper; an A4 bill photographed whole at 4 to 5.
 */
private const val MIN_FONT_POINTS = 6.5f

/** The page has to enlarge the receipt at least this much, or its page would be mostly empty for nothing. */
private const val MIN_ENLARGEMENT = 1.25f

/**
 * A line box is about this much of the font size tall: 0.7 for capitals and digits, 0.93 for text with
 * descenders, which is what receipts are made of. Not measured on a device.
 */
private const val BOX_PER_FONT_SIZE = 0.8f

/** Up to this share of the characters may be smaller than the rest: VAT tables, footers and legal print. */
private const val SMALL_PRINT_SHARE = 0.1

/** Tilted lines get noisier to measure, and a saved scan has been turned upright; lines past 30 degrees are left out. */
private const val MAX_TILT_COS2 = 0.5

/** Lines of fewer characters are noise or a logo. */
private const val MIN_CHARACTERS = 3

/**
 * Whether the receipt that [ocrText] was read from should have a page of its own.
 *
 * [ocrText] is `OcrLine.format` text in the pixel space of the photo, null for an expense that was typed in.
 * [halfScale] and [fullScale] are the points per photo pixel of the photo in the two-per-page layout and on a page
 * of its own. A receipt without readable lines never gets a page, nor does one that the page would not enlarge,
 * such as a register slip, which is as tall as a page in both cases.
 */
internal fun needsFullPage(ocrText: String?, halfScale: Float, fullScale: Float): Boolean {
    val height = ocrText?.let(::readLines)?.let(::smallTextHeight) ?: return false
    return height * halfScale / BOX_PER_FONT_SIZE < MIN_FONT_POINTS && fullScale >= MIN_ENLARGEMENT * halfScale
}

private fun readLines(ocrText: String): List<OcrLine>? = try {
    OcrLine.parse(ocrText)
} catch (e: Exception) {
    null
}

/**
 * The height in pixels below which at most [SMALL_PRINT_SHARE] of the characters in [lines] fall, or null if there
 * are no usable lines. Counting characters, not lines, lets the text that fills the receipt decide, not a line of
 * fine print.
 */
internal fun smallTextHeight(lines: List<OcrLine>): Float? {
    val sized = lines.mapNotNull { line ->
        val characters = line.text.count { !it.isWhitespace() }
        if (characters < MIN_CHARACTERS) null else textHeight(line)?.let { it to characters }
    }.sortedBy { it.first }
    val limit = SMALL_PRINT_SHARE * sized.sumOf { it.second }
    var smaller = 0
    for ((height, characters) in sized) {
        smaller += characters
        if (smaller > limit) return height.toFloat()
    }
    return null
}

/**
 * The height of the text itself. The box of a tilted line is taller than its text, by the line's length times the
 * sine of the tilt: with box width bw and height bh, text height h and length w, bh = w·sin + h·cos and
 * bw = w·cos + h·sin, so h = (bh·cos - bw·sin) / (cos² - sin²).
 */
private fun textHeight(line: OcrLine): Double? {
    val box = line.box
    val tilt = Math.toRadians(line.angle.toDouble())
    val s = abs(sin(tilt))
    val c = abs(cos(tilt))
    val cos2 = c * c - s * s
    if (cos2 < MAX_TILT_COS2) return null
    return ((box.height * c - box.width * s) / cos2).takeIf { it > 0.0 }
}
