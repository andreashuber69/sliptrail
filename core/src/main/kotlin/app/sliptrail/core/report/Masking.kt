package app.sliptrail.core.report

import app.sliptrail.core.isoCurrencies
import app.sliptrail.core.parser.OcrLine
import app.sliptrail.core.parser.currencyWords
import app.sliptrail.core.parser.keywordWords
import app.sliptrail.core.parser.normalize
import app.sliptrail.core.parser.otherCodes
import app.sliptrail.core.parser.tokenize
import app.sliptrail.core.parser.units

/** Digit runs of this length are the numbers of cards, accounts, tax IDs, receipts and products. */
internal const val LONG_NUMBER = 7

private val longNumber = Regex("[0-9]{$LONG_NUMBER,}")
private val letters = Regex("[\\p{L}\\p{M}]+")

// A VAT ID or the like: "DE123456789", "GB 123 4567 89", "CHE-123.456.789", or masked "GB *** **** **".
private val numberFollows = Regex("[ -]?[0-9*]")

/** A digit, or a character ML Kit reads in a digit's place, as the parser takes them. */
private const val DIGITS = "0123456789OoIl|"
private const val DIGIT = "[$DIGITS]"

/**
 * In an IBAN, a [DIGIT], or a letter next to a real digit, which OCR may read for a digit, as S for 5 in "S295". Atomic, since
 * O, o, I and l match more than one branch, and trying each on a long line that is no IBAN takes seconds.
 */
private const val IBAN_DIGIT = "(?>$DIGIT|(?<=[0-9])\\p{L}|\\p{L}(?=[0-9]))"

/**
 * An IBAN as printed: country code, two check digits, then the account in groups, as in "CH93 0076 2011 6238 5295 7", and
 * "GB29 NWBK 6016 1331 9268 19" for a bank code of letters. OCR may split the groups elsewhere. A date or amount right
 * behind it ("... 5295 7 07.12.2026", "... 5295 7 12.50") is not part of it.
 */
private val iban = Regex(
    "(?<![\\p{L}\\p{N}])\\p{Lu}{2} ?$IBAN_DIGIT{2}(?: ?\\p{Lu}{4})?(?: ?$IBAN_DIGIT){10,30}(?![\\p{L}\\p{N}]|[.,:/-]$DIGIT)",
)

/** A group of a [groupedNumber]: [DIGIT]s with at least one real digit, maybe in parentheses, as "(0)". */
private const val GROUP = "(?>\\(?(?=$DIGIT*[0-9])$DIGIT+\\)?)"

/** Between two groups: a space, or a dash, slash or dot with or without spaces, or nothing after a parenthesis, as in "(0)44". */
private const val GAP = "(?: ?[-/.] ?| |(?<=\\)))"

/**
 * Digits in groups, as phone, fax and tax numbers are printed: "+41 (0)44 123 45 67", "0123 / 456789", "12/345/67890",
 * "GB 123 4567 89". Not part of a longer number or word, and not followed by decimals.
 */
private val groupedNumber = Regex(
    "(?<![\\p{L}\\p{N}|])(?<!\\p{N}[.,'’:])\\+?$GROUP(?:$GAP$GROUP)+(?![\\p{L}\\p{N}|%]|[.,'’:]$DIGIT)",
)

/** A VAT ID's country code right before its number, as "GB " or "CHE-". */
private val idPrefix = Regex("(?<!\\p{L})(\\p{Lu}{2,3})([ -]?)\\z")

/** A whole number in groups of thousands, which the parser reads as one amount: "1 250 000", "1.250.000". */
private val thousands = Regex("$DIGIT{1,3}(?:[ .]$DIGIT{3})+")

/** Between the day, month and year of a [looseDate]. */
private const val LOOSE = "[ ./-]{1,3}"

/**
 * A date whose separators OCR lost or garbled, as "08 12 2026", which the parser doesn't read as a date. The groups of
 * the day and month are captured, for [hasDayAndMonth].
 */
private val looseDate = Regex(
    "(?<![\\p{N}|])(?:($DIGIT{1,2})$LOOSE($DIGIT{1,2})${LOOSE}2[0Oo]$DIGIT{2}|2[0Oo]$DIGIT{2}$LOOSE($DIGIT{1,2})$LOOSE($DIGIT{1,2}))" +
        "(?![\\p{N}|])",
)

/** Whether one short group of a [looseDate] can be a month and the other a day, unlike "089 12 34 2045", a phone number. */
private fun MatchResult.hasDayAndMonth(): Boolean {
    val (a, b) = groupValues.drop(1).filter { it.isNotEmpty() }.map { group ->
        group.map { if (it in "Oo") '0' else if (it in "Il|") '1' else it }.joinToString("").toInt()
    }
    return minOf(a, b) in 1..12 && maxOf(a, b) <= 31
}

/** What joins the parts of a number at a dash or slash, as in "0123 / 456789". */
private val dashOrSlash = Regex(" ?[-/] ?")

/** The trunk prefix of a phone number in parentheses, as in "(0)44 123 45 67". */
private val trunkZero = Regex("\\([0Oo]\\)")

/** The words that the parser looks for. A phrase's words may run together ("zuzahlen"), so the whole phrase counts too. */
private val known: Set<String> = (keywordWords + currencyWords + units).flatMapTo(mutableSetOf()) { phrase ->
    phrase.split(' ') + phrase.replace(" ", "")
}

/**
 * [total], as the misread report's table shows it, with each run of [LONG_NUMBER] or more digits as *: the parser may take
 * a card or barcode number for the total, and the user may have saved it.
 */
internal fun maskTotal(total: String) = longNumber.replace(total) { "*".repeat(it.value.length) }

/** [lines] with their text masked by [maskText]; the boxes and angles stay. */
internal fun maskLines(lines: List<OcrLine>) = lines.map { it.copy(text = maskText(it.text)) }

/**
 * Hides what could identify the shop or the customer while the parser still reads the receipt the same way.
 * Letters of any word the parser doesn't look for become x (X for capitals), and runs of [LONG_NUMBER] or
 * more digits, whole IBANs and the digits of phone, fax and tax numbers (see [isIdNumber]) become * (spaces
 * and other signs stay), which keeps the text's length. Single letters, dates, times and amounts stay.
 *
 * Other grouped numbers such as "1 250 000" stay, since they may be amounts, and so does a word that the
 * parser looks for, such as a shop called "Total".
 */
internal fun maskText(text: String): String {
    val tokens = tokenize(text)
    val dateTimes = (tokens.dates.map { it.range } + tokens.times.map { it.range })
    val amounts = tokens.amounts.map { it.range }
    fun IntRange.touches(others: List<IntRange>) = others.any { first <= it.last && it.first <= last }

    val masked = StringBuilder(text)
    for (number in longNumber.findAll(text)) {
        if (!number.range.touches(dateTimes)) number.range.forEach { masked[it] = '*' }
    }
    for (word in letters.findAll(text)) {
        val prefix = word.value.length in 2..3 && word.value.all { it.isUpperCase() } && numberFollows.matchesAt(text, word.range.last + 1)
        // Letters inside an amount may be OCR's stand-ins for digits: "1.OO", "l0,50".
        if (word.value.length == 1 || prefix || normalize(word.value) in known || word.value in otherCodes || word.range.touches(dateTimes + amounts)) continue
        word.range.forEach { masked[it] = hide(text[it]) }
    }
    for (account in iban.findAll(text)) {
        account.range.filter { text[it] != ' ' && dateTimes.none { range -> it in range } }.forEach { masked[it] = '*' }
    }
    // Dates, times and amounts with cents can't be part of a grouped number: "Tel. 0123 / 456789 08.12.2026". Nor can a
    // date that the parser missed, so that the report still shows the misread: "08 12 2026 14 37".
    val rest = StringBuilder(text)
    (dateTimes + tokens.amounts.filter { it.hasCents }.map { it.range }).forEach { range -> range.forEach { rest[it] = 'x' } }
    looseDate.findAll(rest.toString()).filter { it.hasDayAndMonth() }.forEach { date -> date.range.forEach { rest[it] = 'x' } }
    for (number in groupedNumber.findAll(rest)) {
        if (isIdNumber(text, number)) number.range.filter { text[it] in DIGITS }.forEach { masked[it] = '*' }
    }
    return masked.toString()
}

/**
 * Whether a grouped number of [LONG_NUMBER] or more digits is a phone, fax, tax or other ID number rather than amounts
 * such as "1 250 000" or "12 990 -1 000", which a currency without cents prints. A country code (+41), a 0 in
 * parentheses ("(0)44 123 45 67"), a first group of two or more digits that starts with 0 ("044 123 45 67"), a slash or
 * dash between parts that are no groups of thousands ("12/345/67890", "556123-4567") or a code of two or three capitals
 * in front ("GB 123 4567 89") marks it. A currency code ("USD 1234 5678"), or a code in front of groups of thousands
 * ("SUM 1 250 000"), counts only with a dash between it and the number, as in "CHE-123.456.789", or in front of 9 or
 * more digits if it is no word the parser looks for, as in "CHE 123.456.789".
 */
private fun isIdNumber(text: String, number: MatchResult): Boolean {
    val value = number.value
    val digits = value.count { it in DIGITS }
    if (digits < LONG_NUMBER) return false
    val first = value.trimStart('+', '(').takeWhile { it in DIGITS }
    val parts = value.split(dashOrSlash)
    val prefix = idPrefix.find(text.substring(0, number.range.first))?.groupValues
    val vatId = prefix != null && (
        prefix[2] == "-" ||
            prefix[1] !in isoCurrencies && (!thousands.matches(value) || digits >= 9 && normalize(prefix[1]) !in known)
        )
    return value.startsWith('+') || trunkZero.containsMatchIn(value) || first.length >= 2 && first[0] in "0Oo" ||
        parts.size > 1 && parts.none { thousands.matches(it) } || vatId
}

// The parser takes Icelandic letters as a sign of the Icelandic krona.
private fun hide(c: Char) = when {
    c in "ðþÐÞ" -> c
    c.isUpperCase() -> 'X'
    else -> 'x'
}
