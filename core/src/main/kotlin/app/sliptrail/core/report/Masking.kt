package app.sliptrail.core.report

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
private const val DIGIT = "[0-9OoIl|]"

/** In an IBAN, a [DIGIT], or a letter next to a real digit, which OCR may read for a digit, as S for 5 in "S295". */
private const val IBAN_DIGIT = "(?:$DIGIT|(?<=[0-9])\\p{L}|\\p{L}(?=[0-9]))"

/**
 * An IBAN as printed: country code, two check digits, then the account in groups, as in "CH93 0076 2011 6238 5295 7", and
 * "GB29 NWBK 6016 1331 9268 19" for a bank code of letters. OCR may split the groups elsewhere. A date or amount right
 * behind it ("... 5295 7 07.12.2026", "... 5295 7 12.50") is not part of it.
 */
private val iban = Regex(
    "(?<![\\p{L}\\p{N}])\\p{Lu}{2} ?$IBAN_DIGIT{2}(?: ?\\p{Lu}{4})?(?: ?$IBAN_DIGIT){10,30}(?![\\p{L}\\p{N}]|[.,:/-]$DIGIT)",
)

/** The words that the parser looks for. A phrase's words may run together ("zuzahlen"), so the whole phrase counts too. */
private val known: Set<String> = (keywordWords + currencyWords + units).flatMapTo(mutableSetOf()) { phrase ->
    phrase.split(' ') + phrase.replace(" ", "")
}

/** [lines] with their text masked by [maskText]; the boxes and angles stay. */
internal fun maskLines(lines: List<OcrLine>) = lines.map { it.copy(text = maskText(it.text)) }

/**
 * Hides what could identify the shop or the customer while the parser still reads the receipt the same way.
 * Letters of any word the parser doesn't look for become x (X for capitals), and runs of [LONG_NUMBER] or
 * more digits and whole IBANs become * (spaces stay), which keeps the text's length. Single letters, dates,
 * times and amounts stay.
 *
 * Other grouped numbers such as "030 12 34 56" stay, and so does a word that the parser looks for, such as
 * a shop called "Total".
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
    return masked.toString()
}

// The parser takes Icelandic letters as a sign of the Icelandic krona.
private fun hide(c: Char) = when {
    c in "ðþÐÞ" -> c
    c.isUpperCase() -> 'X'
    else -> 'x'
}
