package ledger.receipt.core.report

import ledger.receipt.core.parser.OcrLine
import ledger.receipt.core.parser.currencyWords
import ledger.receipt.core.parser.keywordWords
import ledger.receipt.core.parser.normalize
import ledger.receipt.core.parser.otherCodes
import ledger.receipt.core.parser.tokenize
import ledger.receipt.core.parser.units

/** Digit runs of this length are the numbers of cards, accounts, tax IDs, receipts and products. */
internal const val LONG_NUMBER = 7

private val longNumber = Regex("[0-9]{$LONG_NUMBER,}")
private val letters = Regex("[\\p{L}\\p{M}]+")

// A VAT ID or the like: "DE123456789", "GB 123 4567 89", "CHE-123.456.789", or masked "GB *** **** **".
private val numberFollows = Regex("[ -]?[0-9*]")

/** The words that the parser looks for. A phrase's words may run together ("zuzahlen"), so the whole phrase counts too. */
private val known: Set<String> = (keywordWords + currencyWords + units).flatMapTo(mutableSetOf()) { phrase ->
    phrase.split(' ') + phrase.replace(" ", "")
}

/** [lines] with their text masked by [maskText]; the boxes and angles stay. */
internal fun maskLines(lines: List<OcrLine>) = lines.map { it.copy(text = maskText(it.text)) }

/**
 * Hides what could identify the shop or the customer while the parser still reads the receipt the same way.
 * Letters of any word the parser doesn't look for become x (X for capitals), and runs of [LONG_NUMBER] or
 * more digits become *, which keeps the text's length. Single letters, dates, times and amounts stay.
 *
 * Grouped numbers such as "030 12 34 56" stay, and so does a word that the parser looks for, such as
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
    return masked.toString()
}

// The parser takes Icelandic letters as a sign of the Icelandic krona.
private fun hide(c: Char) = when {
    c in "ðþÐÞ" -> c
    c.isUpperCase() -> 'X'
    else -> 'x'
}
