package ledger.receipt.core

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * The part of a receipt that counts in a report: [numerator]/[denominator] of its total, in lowest terms, so 2/4
 * is 1/2. At most 1, and the denominator at most [MAX_DENOMINATOR]. Build one with [of] or [parse].
 */
class Share private constructor(val numerator: Int, val denominator: Int) {
    /** True for 1/1, the share of every receipt that is not split. */
    val isAll get() = denominator == 1

    /** The part of [minor] that counts, rounded half up to a whole minor unit. */
    fun of(minor: Long): Long = BigDecimal.valueOf(minor).multiply(BigDecimal(numerator))
        .divide(BigDecimal(denominator), 0, RoundingMode.HALF_UP).longValueExact()

    override fun equals(other: Any?) = other is Share && other.numerator == numerator && other.denominator == denominator

    override fun hashCode() = 31 * numerator + denominator

    /** For example "1/3"; [parse] reads it back. */
    override fun toString() = "$numerator/$denominator"

    companion object {
        const val MAX_DENOMINATOR = 100

        val ALL = Share(1, 1)

        /** The presets of the edit form, besides [ALL]. */
        val PRESETS = listOf(of(1, 2), of(1, 3), of(2, 3), of(1, 4), of(3, 4)).map { checkNotNull(it) }

        /** The share of [numerator] parts out of [denominator], or null unless 0 < numerator <= denominator <= [MAX_DENOMINATOR]. */
        fun of(numerator: Int, denominator: Int): Share? {
            if (numerator < 1 || numerator > denominator || denominator > MAX_DENOMINATOR) return null
            val divisor = gcd(numerator, denominator)
            return Share(numerator / divisor, denominator / divisor)
        }

        private val FRACTION = Regex("""\s*(\d{1,3})\s*/\s*(\d{1,3})\s*""")

        /** Reads "1/3", spaces around the slash allowed; null for anything else, or a number that [of] refuses. */
        fun parse(text: String): Share? {
            val (numerator, denominator) = FRACTION.matchEntire(text)?.destructured ?: return null
            return of(numerator.toInt(), denominator.toInt())
        }

        private tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
    }
}
