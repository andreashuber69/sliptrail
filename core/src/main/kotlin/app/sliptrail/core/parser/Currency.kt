package app.sliptrail.core.parser

import app.sliptrail.core.fractionDigits
import app.sliptrail.core.isoCurrencies
import app.sliptrail.core.parser.Confidence.HIGH
import app.sliptrail.core.parser.Confidence.LOW
import app.sliptrail.core.parser.Confidence.MEDIUM
import app.sliptrail.core.parser.Reason.Key
import app.sliptrail.core.targetCurrencies

/** Whether receipts in [currency] usually print amounts without cents: it has no minor unit, or is HUF. */
internal fun printsWholeUnits(currency: String?) = currency != null && (currency == "HUF" || fractionDigits(currency) == 0)

/**
 * Finds the currency from ISO codes and currency signs, counting those on the total and payment
 * rows three times. "kr" is settled by Nordic words; without any sign, VAT numbers and tax words
 * give a guess.
 */
internal fun findCurrency(rows: List<Row>): Field<String>? {
    val scores = mutableMapOf<String, Int>()
    val rowsOf = mutableMapOf<String, MutableList<Row>>()
    val onTotal = mutableSetOf<String>()
    for (row in rows) {
        // A total's amount may stand on the row under its label.
        val labelAbove = rows.getOrNull(row.index - 1)?.takeIf { it.totalStrength > 0 && it.tokens.amounts.isEmpty() }
        val found = row.currencySigns(underLabel = labelAbove != null)
        val totalRow = row.totalStrength > 0 || labelAbove != null
        for (code in found) {
            scores.merge(code, if (totalRow || row.isCash || row.isCard) 3 else 1, Int::plus)
            rowsOf.getOrPut(code) { mutableListOf() } += row
            if (totalRow) onTotal += code
        }
    }

    val best = scores.entries.maxByOrNull { it.value } ?: return guessFromCues(rows)
    if (best.key == KR) {
        val code = nordicCodes.filter { it in scores }.maxByOrNull { scores.getValue(it) }
            ?: nordic(rows.joinToString("\n") { it.text })
            ?: return null
        return Field(code, MEDIUM, Evidence(rowsOf.getValue(KR).flatMap { it.lines }, Reason(nordicLanguage.getValue(code))))
    }
    val rivals = scores.filter { it.key != best.key && it.value * 2 > best.value }.entries.sortedByDescending { it.value }
    val confidence = when {
        rivals.isNotEmpty() -> LOW
        best.key in onTotal || best.value >= 3 -> HIGH
        else -> MEDIUM
    }
    val several = (listOf(best.key) + rivals.map { it.key }).filter { it != KR }
    val reason = when {
        several.size > 1 -> Reason(Key.CURRENCIES, listOf(listed(several)))
        best.key in onTotal -> Reason(Key.SIGN_ON_TOTAL)
        else -> Reason(Key.SIGN_ON_ROWS, listOf(rowsOf.getValue(best.key).size))
    }
    return Field(best.key, confidence, Evidence(rowsOf.getValue(best.key).flatMap { it.lines }, reason))
}

/** Whether the row shows a currency code or sign, which makes a whole number on it an amount. */
internal fun Row.hasCurrencySign() = currencySigns().isNotEmpty()

/** The ISO codes that the row's signs stand for; "kr" alone settles none. [underLabel]: see [currencySigns]. */
internal fun Row.currencyCodes(underLabel: Boolean = false) = currencySigns(underLabel) - KR

/**
 * The currencies whose codes or signs the row shows; [KR] for "kr". The codes of the target
 * currencies, € and £ count anywhere; sign words such as "fr" or "ft" only right next to an amount,
 * since they are words or parts of VAT numbers elsewhere; the codes of all other currencies only
 * right next to an amount on a total, subtotal or payment row, or, with [underLabel], on the row
 * under a total's label, since items and addresses spell them too.
 */
private fun Row.currencySigns(underLabel: Boolean = false): Set<String> {
    val found = targetCodes.findAll(text).map { it.value }.toMutableSet()
    if ('€' in text) found += "EUR"
    if ('£' in text) found += "GBP"
    for (amount in tokens.amounts.filter { it.hasCents || endsRow(it) }) {
        if (text.substring(amount.range).endsWith(":-")) found += KR
        val before = normalize(text.substring(0, amount.range.first))
        val after = normalize(text.substring(amount.range.last + 1))
        if (isMoneyRow || underLabel) {
            otherCodeBefore.find(text.substring(0, amount.range.first))?.let { found += it.groupValues[1] }
            otherCodeAfter.find(text.substring(amount.range.last + 1))?.let { found += it.groupValues[1] }
        }
        found += signs.filter { it.before.containsMatchIn(before) || it.after.containsMatchIn(after) }.map { it.code }
    }
    return found
}

private const val KR = "kr"

private val targetCodes = Regex("(?<!\\p{L})(${targetCurrencies.joinToString("|")})(?!\\p{L})")

// Codes that are also words in some language, which a shop's items may use; the user picks these.
private val wordCodes = setOf("ALL", "BOB", "COP", "CUP", "DOP", "GEL", "MAD", "MOP", "PEN", "SOS", "TOP", "TRY")

/** The codes of the other ISO currencies, counted only in capitals right next to an amount on a money row. */
internal val otherCodes = isoCurrencies - targetCurrencies.toSet() - wordCodes
private val otherCodeBefore = Regex("(?<!\\p{L})(${otherCodes.joinToString("|")})\\s*$")
private val otherCodeAfter = Regex("^\\s*(${otherCodes.joinToString("|")})(?!\\p{L})")

/** Words for a currency in normalized text, as they stand right before or after an amount. */
private class Sign(val code: String, vararg val words: String) {
    private val word = words.joinToString("|", "(?:", ")")

    // Not the end of a domain name such as "exemple.fr".
    val before = Regex("(?<![\\p{L}./@])$word\\.?\\s*$")
    val after = Regex("^\\s*$word(?!\\p{L})")
}

private val signs = listOf(
    Sign("EUR", "eur", "euro", "euros"),
    Sign("CHF", "chf", "sfr", "fr", "frs"),
    Sign("GBP", "gbp"),
    Sign("PLN", "pln", "zl"),
    Sign("CZK", "czk", "kc"),
    Sign("HUF", "huf", "ft"),
    Sign("RON", "ron", "lei", "leu"),
    Sign("SEK", "sek"),
    Sign("NOK", "nok"),
    Sign("DKK", "dkk"),
    Sign("ISK", "isk"),
    Sign(KR, "kr"),
)

private val nordicCodes = listOf("SEK", "NOK", "DKK", "ISK")

/** The reason that names the language whose words settle "kr". */
private val nordicLanguage = mapOf("SEK" to Key.KR_SWEDISH, "NOK" to Key.KR_NORWEGIAN, "DKK" to Key.KR_DANISH, "ISK" to Key.KR_ICELANDIC)

private val nordicWords = mapOf(
    "SEK" to Keywords(
        "att betala", "kvitto", "vaxel", "betalkort", "kortbetalning", "varav moms", "summa", "totalt", "moms",
        "kontant", "org nr", "tack for",
    ),
    "NOK" to Keywords(
        "a betale", "mva", "herav mva", "kvittering", "bankkort", "veksel", "tilbake", "foretaksregisteret", "totalt",
        "sum", "kontant", "org nr", "takk",
    ),
    "DKK" to Keywords(
        "at betale", "i alt", "byttepenge", "dankort", "heraf moms", "cvr", "moms", "kvittering", "kontant", "tak",
    ),
    "ISK" to Keywords("samtals", "alls", "til greidslu", "kvittun", "vsk", "greitt", "skiptimynt", "takk fyrir", "kt"),
)

/** The Nordic currency whose language the receipt's words match best, or null if none stands out. */
private fun nordic(text: String): String? {
    val normalized = normalize(text)
    val scores = nordicCodes.associateWith { code ->
        nordicWords.getValue(code).count(normalized) + when {
            code == "ISK" && text.any { it in "ðþÐÞ" } -> 3
            code == "SEK" && Regex("\\d:-").containsMatchIn(text) -> 2
            else -> 0
        }
    }
    val best = scores.maxBy { it.value }
    return best.key.takeIf { best.value > 0 && scores.count { it.value == best.value } == 1 }
}

/** Whether the text shows Swedish words, "kr", "SEK" or ":-", which is what makes a colon in a price likely. */
internal fun looksSwedish(text: String) =
    nordic(text) == "SEK" || Regex("(?<!\\p{L})(?:sek|kr)(?!\\p{L})", RegexOption.IGNORE_CASE).containsMatchIn(text)

// Masked digits in fixtures and misread reports, as well as real ones.
private const val DIGIT = "[0-9*#•]"

private class Cue(
    val currency: String,
    val weight: Int,
    val regex: Regex,
    val onNormalized: Boolean = true,
    val words: List<String> = emptyList(),
) {
    fun matches(row: Row) = regex.containsMatchIn(if (onNormalized) row.normalized else row.text)
}

private fun words(currency: String, weight: Int, vararg words: String) = Cue(
    currency,
    weight,
    Regex(words.joinToString("|", "(?<![\\p{L}\\p{N}])(?:", ")(?!\\p{L})") { it.replace(" ", "[\\s.\\-]*") }),
    words = words.asList(),
)

private fun vatId(currency: String, pattern: String) =
    Cue(currency, 3, Regex("(?<!\\p{L})(?:$pattern)"), onNormalized = false)

// Country hints for receipts without a currency sign: VAT numbers, tax names and fiscal headings.
private val cues = listOf(
    vatId("CHF", "CHE[- ]?$DIGIT{3}"),
    Cue("CHF", 2, Regex("(?<![\\d.,])(?:8[.,]1|2[.,]6|3[.,]8|7[.,]7) ?%"), onNormalized = false),
    // Beside a tax word the rate is enough, as OCR may misread the "%": "MWST 2.6Z".
    Cue("CHF", 3, Regex("(?<!\\p{L})(?:mwst|tva|iva)[^\\d]{0,12}(?:8[.,]1|2[.,]6|3[.,]8|7[.,]7)(?![.,]?\\d)")),
    vatId(
        "EUR",
        "(?:ATU|DE|IT|NL|BE ?0|PT|IE|FI|EE|LV|LT|LU|MT|SI|SK|HR|CY|FR ?[0-9A-Z*#•]{2} ?|ES[0-9A-Z*#•])$DIGIT{7}",
    ),
    words("EUR", 2, "btw", "alv", "pvn", "pvm", "ddv", "pdv", "siret", "partita iva", "p iva", "kassenbon"),
    words("EUR", 1, "mwst", "ust", "iva", "tva"),
    vatId("GBP", "GB ?$DIGIT{3} ?$DIGIT{4} ?$DIGIT{2}"),
    vatId("PLN", "PL ?$DIGIT{10}"),
    words("PLN", 3, "paragon fiskalny"),
    words("PLN", 2, "ptu", "nip"),
    vatId("CZK", "CZ ?$DIGIT{8}"),
    words("CZK", 2, "uctenka", "danovy doklad"),
    vatId("HUF", "HU ?$DIGIT{8}"),
    words("HUF", 3, "nyugta", "adoszam"),
    words("HUF", 2, "afa"),
    vatId("RON", "RO ?$DIGIT{2,10}(?!\\d)"),
    words("RON", 3, "bon fiscal"),
    words("RON", 1, "cif", "cui"),
    vatId("SEK", "SE ?$DIGIT{10}01"),
    vatId("NOK", "NO ?$DIGIT{9} ?MVA"),
    vatId("DKK", "DK ?$DIGIT{8}"),
)

/** Every word and phrase that the currency rules look for, as written (normalized). */
internal val currencyWords: List<String> =
    signs.flatMap { it.words.asList() } + nordicWords.values.flatMap { it.words.asList() } + cues.flatMap { it.words }

private fun guessFromCues(rows: List<Row>): Field<String>? {
    val hits = cues.flatMap { cue -> rows.filter(cue::matches).map { cue to it } }
    val scores = hits.groupBy({ it.first.currency }, { it.first.weight }).mapValues { it.value.sum() }.toMutableMap()
    nordic(rows.joinToString("\n") { it.text })?.let { scores.merge(it, 2, Int::plus) }
    val best = scores.maxByOrNull { it.value } ?: return null
    if (scores.count { it.value == best.value } > 1) return null
    val lines = hits.filter { it.first.currency == best.key }.flatMap { it.second.lines }.distinct()
    return Field(best.key, LOW, Evidence(lines, Reason(Key.NO_SIGN)))
}
