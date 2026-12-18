package app.sliptrail.core.parser

import kotlin.math.abs
import kotlin.math.roundToInt

/** Lines with fewer letters and digits than this have no reliable angle. */
private const val MIN_CHARACTERS = 3

/** A line rotated by more than this from a quarter turn is merely tilted, and says nothing about the page's orientation. */
private const val MAX_TILT = 30.0

/** The share of the text that must be rotated alike before the photo is turned. */
private const val MAJORITY = 0.6

/**
 * How many quarter turns clockwise bring the photo's text upright: 0 if it already is, or if the lines
 * don't agree. ML Kit reads text that is sideways or upside down and gives each line's rotation
 * (clockwise positive), so the answer is the quarter turn that most of the text, by letters and digits,
 * is rotated by, undone.
 */
fun uprightTurns(lines: List<OcrLine>): Int {
    val weight = DoubleArray(4)
    for (line in lines) {
        val characters = line.text.count { it.isLetterOrDigit() }
        val quarter = (line.angle / 90.0).roundToInt()
        if (characters >= MIN_CHARACTERS && abs(line.angle - quarter * 90.0) <= MAX_TILT) {
            weight[Math.floorMod(quarter, 4)] += characters.toDouble()
        }
    }
    val rotated = weight.indices.maxBy { weight[it] }
    return if (rotated == 0 || weight[rotated] < MAJORITY * weight.sum()) 0 else 4 - rotated
}

/** How much text [lines] hold, to tell whether reading a photo again after turning it did any better. */
fun readableCharacters(lines: List<OcrLine>): Int = lines.sumOf { line -> line.text.count { it.isLetterOrDigit() } }

/** The share of its characters that a turned photo must read again to be kept: a dense page reads alike either way, give or take noise. */
private const val TURNED_KEEPS = 0.9

/**
 * Whether the photo that was turned upright ([after]) reads as well as it did sideways or upside down ([before]). Once the lines
 * agree that the text is turned, only a photo that reads clearly worse stays as it was: a table of small print gave 1,000 characters
 * either way, and the turn was lost to noise.
 */
fun turnedReadsAsWell(before: List<OcrLine>, after: List<OcrLine>): Boolean = readableCharacters(after) >= TURNED_KEEPS * readableCharacters(before)
