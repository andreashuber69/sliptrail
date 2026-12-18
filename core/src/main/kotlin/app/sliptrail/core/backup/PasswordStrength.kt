package app.sliptrail.core.backup

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log2

/** How hard a password is to guess, as the indicator under the password field shows it. It advises and never blocks. */
enum class PasswordStrength { WEAK, FAIR, STRONG }

// Bits of guessing effort from which a password counts as FAIR or STRONG: 8 random characters of every kind come to 53 bits,
// 12 to 79.
private const val FAIR_BITS = 55.0
private const val STRONG_BITS = 75.0

// The favourites that any list of leaked passwords starts with, after the digits and signs at their end are cut off.
private val COMMON = setOf(
    "password", "passwort", "passw0rd", "qwerty", "qwertz", "qwertyuiop", "azerty", "asdfghjkl", "zxcvbnm", "letmein", "welcome",
    "admin", "login", "iloveyou", "monkey", "dragon", "master", "sunshine", "secret", "changeme", "hello", "hallo", "geheim",
)

// The sizes of the alphabets a guesser has to try for a character, by kind: lower case, upper case, digit, anything else.
private val ALPHABETS = intArrayOf(26, 26, 10, 33)

private fun kind(point: Int) = when {
    Character.isLowerCase(point) -> 0
    Character.isUpperCase(point) -> 1
    Character.isDigit(point) -> 2
    else -> 3
}

/** Rates [password] as [PasswordStrength]; only an estimate, which cannot know a name or a phrase that a guesser would try early. */
fun passwordStrength(password: String): PasswordStrength {
    val bits = guessBits(password)
    return when {
        bits >= STRONG_BITS -> PasswordStrength.STRONG
        bits >= FAIR_BITS -> PasswordStrength.FAIR
        else -> PasswordStrength.WEAK
    }
}

/**
 * The bits that a guesser needs: the characters that bring something new (not a repeat, not one more step of "abc" or "321"
 * and not a block that repeats) times the bits of the alphabet they come from; 0 for the common passwords.
 */
internal fun guessBits(password: String): Double {
    val text = Normalizer.normalize(password, Normalizer.Form.NFKC)
    if (text.lowercase(Locale.ROOT).trimEnd { !it.isLetter() } in COMMON) return 0.0
    val points = text.codePoints().toArray()
    if (points.isEmpty()) return 0.0
    val block = (1..points.size).first { size -> points.indices.all { points[it] == points[it % size] } }
    var counted = 0
    var step = 0
    for (i in 0 until block) {
        val next = if (i == 0) 0 else points[i] - points[i - 1]
        if (i == 0 || !(next == 0 || (abs(next) == 1 && next == step))) counted++
        step = next
    }
    val alphabet = points.take(block).map(::kind).distinct().sumOf { ALPHABETS[it] }
    return counted * log2(alphabet.toDouble())
}
