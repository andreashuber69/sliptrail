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

/** The share of its characters that a turned photo must still read to be kept. */
private const val TURNED_KEEPS = 0.9

/**
 * Whether the photo turned upright ([after]) is kept over the sideways or upside-down one it came from ([before]): its own
 * lines must not ask for another turn, since a wrong turn reads about as many characters but its lines stay rotated, and it must
 * not read clearly worse. The second part was "at least as well", which a dense page of small print may have lost on a few
 * characters of noise (suspected cause of G7 item 3: only one of two sideways pages was turned).
 */
fun keepTurned(before: List<OcrLine>, after: List<OcrLine>): Boolean =
    uprightTurns(after) == 0 && readableCharacters(after) >= TURNED_KEEPS * readableCharacters(before)
