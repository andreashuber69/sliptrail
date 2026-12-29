package app.sliptrail.core.parser

import app.sliptrail.core.parser.Reason.Key
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/**
 * A value read from a row's text, and where in the text it was. A value with a [doubt], the reason why, may
 * have lost a digit to OCR. A year that lost its last digit lists its readings in [options], [value] first;
 * other lost digits give a [Found] for each reading. A [fallback] date was read from numbers that may also be
 * something else, such as a number and a price, so it counts only where the receipt shows no other date.
 */
internal class Found<T>(
    val value: T,
    val range: IntRange,
    val doubt: Reason? = null,
    val options: List<T> = listOf(value),
    val fallback: Boolean = false,
)

/**
 * An amount; [hasCents] is false for a bare integer such as a quantity or postal code. [colon] marks
 * cents after a colon, as Swedish receipts may write 49:50.
 */
internal class Amount(val value: BigDecimal, val hasCents: Boolean, val range: IntRange, val colon: Boolean = false)

/** The dates, times, percentages and amounts in one row's text. */
internal class Tokens(
    val dates: List<Found<LocalDate>>,
    val times: List<Found<LocalTime>>,
    val hasPercent: Boolean,
    val amounts: List<Amount>,
)

/**
 * Reads a row's dates and times first, then its IBANs, percentages and opening hours, then amounts from
 * what's left, so that "08.12.2026", "10%", "08:00-18:00" or an account's groups never count as amounts. With
 * [timesAsAmounts], a row without a date reads "12:50" as an amount instead of a time.
 */
internal fun tokenize(text: String, timesAsAmounts: Boolean = false): Tokens {
    val rest = StringBuilder(text)
    fun mask(range: IntRange) = range.forEach { rest.setCharAt(it, ' ') }

    val dates = findDates(text).onEach { mask(it.range) }
    val dotTimes = dates.mapNotNull { dotTimeAfter(text, it.range.last + 1) }.onEach { mask(it.range) }
    val colonTimes = if (timesAsAmounts && dates.isEmpty()) emptyList() else findTimes(rest.toString())
    val times = colonTimes.onEach { mask(it.range) } + dotTimes
    groupedIban.findAll(rest.toString()).forEach { mask(it.range) }
    val percents = percentRegex.findAll(rest.toString()).filter { plausible(it.groupValues[1]) }.toList()
    percents.forEach { mask(it.range) }
    hoursRange.findAll(rest.toString()).filter { number(it.groupValues[1]) <= 24 && number(it.groupValues[2]) <= 24 }
        .forEach { mask(it.range) }
    return Tokens(dates, times, percents.isNotEmpty(), findAmounts(rest.toString()))
}

/** A digit, or a character ML Kit reads in a digit's place: O and o for 0, I, l and | for 1. */
private const val D = "[0-9OoIl|]"

/** Characters that ML Kit reads for the last digit of a time, as "20:2b" for 20:26 and "19:3/" for 19:37. */
private const val LOOKALIKES = "b/"

/** The digits that [LOOKALIKES] stand for, in the same order. */
private const val LOOKALIKE_DIGITS = "67"

private fun fixDigits(s: String) = buildString(s.length) {
    for (c in s) append(
        when (c) {
            'O', 'o' -> '0'
            'I', 'l', '|' -> '1'
            else -> c
        },
    )
}

private fun number(s: String) = fixDigits(s).toInt()

/** Takes stand-ins for digits only next to real digits, at most one more stand-in than real digits. */
private fun plausible(s: String): Boolean {
    val real = s.count { it in '0'..'9' }
    return real > 0 && s.count { it in "OoIl|" } <= real + 1
}

// Currency codes and signs that may stand right before or after an amount, as in "EUR23,45" or "12,50zł".
private const val SIGN_BEFORE = "EUR|CHF|GBP|PLN|CZK|HUF|RON|SEK|NOK|DKK|ISK|[Kk][Rr]\\.?|S?Fr\\.?"
private const val SIGN_AFTER = "zł|zl|kr|kč|kc|lei|eur|fr|ft"

/** What may follow the last amount of a row: a currency sign or a tax class. */
internal const val ROW_END = "\\s*[\\p{L}€£]{0,3}[.:*-]?\\s*"

// Not part of a longer number such as "23:31:02" or "1.2.3". Cents after a space, as in "8. 40", only end a row,
// not an address such as "Długa 1, 00-001 Warszawa".
private val amountRegex = Regex(
    "(?:(?<![\\p{L}\\p{N}|.,'’:])|(?<=(?<!\\p{L})(?:$SIGN_BEFORE)))" +
        "(-\\s?)?" + // 1: leading minus
        "($D{1,3}(?:[.,'’ ]$D{3})+|$D+)" + // 2: whole part, maybe grouped
        "(?:([.,:])(?:(?<=[.,]) (?=$D{2}$ROW_END\\z))?($D{2})|([.,:])(?:--?|–))?" + // 3: decimal mark, 4: cents, 5: "12,-" or "12:-"
        "(-)?" + // 6: trailing minus
        "(?![\\p{N}|]|(?!(?:$SIGN_AFTER)(?!\\p{L}))\\p{Ll}|[.,'’:]$D)",
)

/** A letter or digit of an IBAN's groups. */
private const val G = "[\\p{Lu}0-9OoIl|]"

/**
 * An IBAN printed in groups of four, the last of which may be shorter, as in "CH93 0076 2011 6238 5295 7". Without spaces it
 * gives no amount anyway. Stricter than the pattern of the misread report, which may hide too much: an amount behind an IBAN
 * or behind any other long number, as in "RE2026110500123 1'290.00", must stay.
 */
private val groupedIban = Regex(
    "(?<![\\p{L}\\p{N}])\\p{Lu}{2}$D{2}(?: $G{4}){2,7}(?: $G{1,3})?(?![\\p{L}\\p{N}]|[.,'’:/-]$D|[.,:][-–])",
)

private fun findAmounts(text: String): List<Amount> = amountRegex.findAll(text).mapNotNull { m ->
    val cents = m.groups[4]?.value
    when {
        !plausible(m.value) -> null
        // "1,5l" is a volume, not an amount with a misread last digit.
        cents != null && cents[0].isDigit() && cents[1] in "Il|" -> null
        else -> {
            val whole = fixDigits(m.groupValues[2]).filter(Char::isDigit)
            val value = BigDecimal(if (cents == null) whole else "$whole.${fixDigits(cents)}")
            val negative = m.groups[1] != null || m.groups[6] != null
            val hasCents = cents != null || m.groups[5] != null
            Amount(if (negative) value.negate() else value, hasCents, m.range, colon = m.groups[3]?.value == ":")
        }
    }
}.toList()

private const val NO_NUMBER_BEFORE = "(?<![\\p{L}\\p{N}.,/-])"
private const val NO_NUMBER_AFTER = "(?![\\p{N}]|[.,]$D)"

// The second separator may be read as a colon after a dot: "14.11:26" for "14.11.26". Not after a dash or slash, as in "Sa 8-12:00".
// A bar between date and time may be read as a 1 glued to a four-digit year: "07.12.20261 18:05".
private val dayFirst = Regex(
    "$NO_NUMBER_BEFORE($D{1,2})([./-]) ?($D{1,2})(?:\\2|(?<=\\. ?$D{1,2}):) ?($D{4}|2[0Oo][0-9]|$D{2})" +
        "(?:(?<=2[0Oo]$D{2})1(?= ?$D{1,2}[:h]$D{2}))?$NO_NUMBER_AFTER",
)
// OCR may read the first dot as a space: "09 12. 26 18:41" for "09.12.26". Only with a two-digit day, a dot second and a
// time right after, and only on a row without another date, since a number and a price before a time may look the same.
private val spacedDayFirst = Regex("$NO_NUMBER_BEFORE($D{2}) ($D{1,2})\\. ?($D{4}|$D{2})(?= +$D{1,2}[:h]$D{2})")
private val yearFirst = Regex("$NO_NUMBER_BEFORE($D{4})([./-]) ?($D{1,2})\\2 ?($D{1,2})\\.?$NO_NUMBER_AFTER")
private val monthName = Regex("$NO_NUMBER_BEFORE($D{1,2})\\.? ?(\\p{L}{3,9})\\.?[ ,-]? ?($D{4}|$D{2})(?![\\p{N}])")

// "December 09, 2026", as English receipts and confirmations write it; the year has four digits, since "Dec 12 26" is not a date.
private val monthFirst = Regex("$NO_NUMBER_BEFORE(\\p{L}{3,9})\\.? ?($D{1,2})(?:st|nd|rd|th)?,? ?($D{4})(?![\\p{N}])")

private val LOST_ONE = Reason(Key.MONTH_LOST_ONE)
private val LOST_DAY_ONE = Reason(Key.DAY_LOST_ONE)
internal val CUT_OFF = Reason(Key.YEAR_CUT_OFF)
private val LOOKALIKE_DIGIT = Reason(Key.TIME_DIGIT_MISREAD)

private fun findDates(text: String): List<Found<LocalDate>> {
    fun Regex.dates(day: Int, month: Int, year: Int, fallback: Boolean = false, monthOf: (String) -> Int? = ::number) = findAll(text).flatMap {
        val (d, m, y) = listOf(day, month, year).map { group -> it.groupValues[group] }
        val monthNumber = monthOf(m)
        if (!plausible(d + y) || monthNumber == null) return@flatMap emptyList()
        if (y.length == 3) return@flatMap listOfNotNull(cutOffYear(number(d), monthNumber, number(y), it.range))
        // "16.1.26" is probably "16.11.26", with a 1 lost: most cash registers pad the month, so next to a two-digit day it more likely lost a 1.
        val months = if (d.length == 2 && m.length == 1 && monthNumber == 1) listOf(1, 11) else listOf(monthNumber)
        // "4.11.26" is probably "14.11.26", with a 1 lost: most cash registers pad the day too, so before a two-digit month a one-digit
        // day more likely lost a 1. Not with a four-digit year, since many receipts write "8.12.2026".
        val lostDay = d.length == 1 && number(d) > 0 && m.length == 2 && y.length == 2
        val days = if (lostDay) listOf(number(d), 10 + number(d)) else listOf(number(d))
        val dates = months.flatMap { month -> days.mapNotNull { day -> date(day, month, number(y)) } }
        val doubt = if (lostDay) LOST_DAY_ONE else LOST_ONE
        dates.map { date -> Found(date, it.range, doubt.takeIf { dates.size > 1 }, fallback = fallback) }
    }

    return listOf(
        dayFirst.dates(1, 3, 4),
        yearFirst.dates(4, 3, 1),
        monthName.dates(1, 2, 3, monthOf = ::monthOf),
        monthFirst.dates(2, 1, 3) { englishMonths[normalize(it)] },
    ).flatMap { it.toList() }.ifEmpty { spacedDayFirst.dates(1, 2, 3, fallback = true).toList() }
}

/**
 * "28-11-202" is a year that lost its last digit, as a label printer's fading print may leave it: any year of that decade
 * may be meant. The regex takes only a real digit last, so that "26|" stays a year of two digits followed by a stray mark.
 */
private fun cutOffYear(day: Int, month: Int, decade: Int, range: IntRange): Found<LocalDate>? {
    val options = (0..9).mapNotNull { date(day, month, decade * 10 + it) }
    return options.firstOrNull()?.let { Found(it, range, CUT_OFF, options) }
}

private fun date(day: Int, month: Int, year: Int): LocalDate? {
    val fullYear = if (year < 100) 2000 + year else year
    if (fullYear !in 2000..2099) return null
    return runCatching { LocalDate.of(fullYear, month, day) }.getOrNull()
}

// Only real month names before the day: "Marktweg 12, 2000 Neuchâtel" is an address.
private val englishMonths = listOf(
    "january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december",
).flatMapIndexed { i, name -> listOf(name to i + 1, name.take(3) to i + 1) }.toMap() + ("sept" to 9)

private fun monthOf(name: String): Int? {
    val n = normalize(name)
    return when {
        n.startsWith("juin") -> 6
        n.startsWith("juil") -> 7
        else -> months[n.take(3)]
    }
}

// English, German, French, Italian, Spanish and Dutch month abbreviations.
private val months = mapOf(
    "jan" to 1, "ene" to 1, "gen" to 1,
    "feb" to 2, "fev" to 2,
    "mar" to 3, "mrt" to 3, "mrz" to 3,
    "apr" to 4, "avr" to 4, "abr" to 4,
    "may" to 5, "mai" to 5, "mag" to 5, "mei" to 5,
    "jun" to 6, "giu" to 6,
    "jul" to 7, "lug" to 7,
    "aug" to 8, "aou" to 8, "ago" to 8,
    "sep" to 9, "set" to 9,
    "oct" to 10, "okt" to 10, "ott" to 10,
    "nov" to 11,
    "dec" to 12, "dez" to 12, "dic" to 12,
)

// Not part of an opening-hours range such as "8:00-20:00".
private val timeRegex = Regex(
    "(?<![\\p{L}\\p{N}.,:])(?<![0-9][:h.][0-9]{2} ?[-–] ?)" +
        "($D{1,2})[:h]($D{2}|$D[$LOOKALIKES](?!\\p{L}))(?::($D{2}))?(?: ?([AaPp])\\.?[Mm]\\.?(?!\\p{L}))?" +
        "(?![\\p{N}]| ?[-–] ?$D{1,2}[:h.]$D{2})",
)

// "14.37" is a time only right after a date, as on Finnish receipts; elsewhere it's an amount.
private val dotTime = Regex("^,? +($D{1,2})\\.($D{2})(?:\\.($D{2}))?$NO_NUMBER_AFTER")

private fun findTimes(text: String) = timeRegex.findAll(text).mapNotNull { m ->
    val lookalike = LOOKALIKES.indexOf(m.groupValues[2].last())
    val minute = if (lookalike < 0) m.groupValues[2] else m.groupValues[2].dropLast(1) + LOOKALIKE_DIGITS[lookalike]
    val doubt = LOOKALIKE_DIGIT.takeIf { lookalike >= 0 }
    time(m, m.groupValues[1], minute, m.groupValues[3], m.groupValues[4])?.let { Found(it, m.range, doubt) }
}.toList()

private fun dotTimeAfter(text: String, start: Int): Found<LocalTime>? {
    val m = dotTime.find(text.substring(start)) ?: return null
    val time = time(m, m.groupValues[1], m.groupValues[2], m.groupValues[3], "") ?: return null
    return Found(time, start + m.range.first..start + m.range.last)
}

private fun time(m: MatchResult, hour: String, minute: String, second: String, amPm: String): LocalTime? {
    if (!plausible(m.value)) return null
    var h = number(hour)
    if (amPm.isNotEmpty()) {
        if (h !in 1..12) return null
        h = h % 12 + if (amPm.lowercase() == "p") 12 else 0
    }
    val s = if (second.isEmpty()) 0 else number(second)
    return runCatching { LocalTime.of(h, number(minute), s) }.getOrNull()?.roundedToMinute()
}

/** The time to the nearest minute, as it reads on the clock: 23:50:53 is 23:51. The day's last minute stays, so that the purchase never moves to the next day. */
private fun LocalTime.roundedToMinute(): LocalTime {
    val minute = truncatedTo(ChronoUnit.MINUTES)
    return if (second >= 30 && minute != LocalTime.of(23, 59)) minute.plusMinutes(1) else minute
}

// Opening hours such as "08:00-18:00" or "0-24:00", which are neither prices nor the purchase time.
private val hoursRange = Regex("(?<![\\p{L}\\p{N}.,:])($D{1,2})(?::$D{2})? ?[-–] ?($D{1,2}):$D{2}(?!\\p{N})")

private val percentRegex = Regex("(?<![\\p{L}\\p{N}.,])($D{1,2}(?:[.,]$D{1,2})?) ?%")
