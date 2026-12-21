package app.sliptrail.core.parser

import app.sliptrail.core.parser.Confidence.LOW
import app.sliptrail.core.parser.Confidence.MEDIUM
import app.sliptrail.core.zeroesForO
import kotlin.math.abs

/** How many rows at the top of the receipt may hold the shop's name. */
private const val HEAD_ROWS = 8

/**
 * Print at least this many times as tall as the receipt's usual text is large. Solved text heights are rough: in the
 * photos of the OCR fixtures, rows at the top other than logos mostly stay below 1.85 times the median, though one
 * reaches 2.25, the logos 3.2 to 4.4; drawn double-size print is 1.8 to 2.
 */
private const val LARGE = 1.7

/**
 * Large print stands out if it is this many times as tall as every other row at the top: in the fixtures, every
 * MEDIUM name stands out by 1.77 or more, and no row read LOW by more than 1.14.
 */
private const val STANDS_OUT = 1.5

/** On a photo tilted more than this many degrees, text heights are too rough to tell print sizes apart. */
private const val STEEP = 30.0

/**
 * Finds the shop's name in the first rows of the receipt, above the first price, each in its largest print only (see
 * [largestPrint]). The first row that may be a name (see [mayBeName]) is MEDIUM if it is in large print that stands
 * out from every other row there, with no number in a row above it or in its own small print, no smaller print kept
 * beside it, on a photo tilted by at most [STEEP] degrees; otherwise the first row that may be a name in large print,
 * or else the first one at all, is a guess. None is HIGH, as nothing else on a receipt confirms a name. A logo or
 * slogan printed larger than the name, a name over two rows, and one with a number in it or on its row are read wrong
 * or not at all.
 */
internal fun findMerchant(rows: List<Row>, layout: Layout): Field<String>? {
    val top = rows.take(HEAD_ROWS).takeWhile { row -> row.tokens.amounts.none { it.hasCents } }
    if (top.isEmpty()) return null
    val large = LARGE * median(rows.flatMap { it.lines }.map(layout::textHeight))
    val head = top.map { it.largestPrint(layout, large) }
    val names = head.filter { it.mayBeName() }
    if (names.isEmpty()) return null

    fun height(row: Row) = row.lines.maxOf(layout::textHeight)
    fun field(row: Row, confidence: Confidence, reason: String) =
        Field(cleaned(row.lines.joinToString(" ") { it.text.trim() }), confidence, Evidence(row.lines, reason))

    val tallest = names.maxBy(::height)
    val first = names.first()
    val standsOut = tallest == first && head.all { it == tallest || height(tallest) >= STANDS_OUT * height(it) }
    // A row above with a number in it may be the name, as in "Beispiel 24", and the large print below a heading; so
    // may small print that [largestPrint] left out, which can be such a row joined to the large print's own.
    val numberAbove = top.take(head.indexOf(tallest) + 1).any { number.containsMatchIn(it.text) }
    // A row that [largestPrint] kept whole, as its large print alone is no name, such as a logo of one letter.
    val smallBeside = tallest.lines.any { STANDS_OUT * layout.textHeight(it) < height(tallest) }
    return when {
        large <= 0 || height(tallest) < large ->
            field(first, LOW, "the first line at the top that looks like a name; none is printed larger")
        standsOut && abs(layout.tilt) > STEEP ->
            field(tallest, LOW, "the largest print at the top, but the photo is too tilted to compare print sizes")
        standsOut && numberAbove -> field(tallest, LOW, "a line in large print, but a line above it may be the name")
        standsOut && smallBeside -> field(tallest, LOW, "large print at the top, but with smaller print beside it")
        standsOut -> field(tallest, MEDIUM, "the largest print at the top")
        else -> {
            val pick = names.first { height(it) >= large }
            val doubt = if (pick == first) "others at the top are about as large" else "a line above it may be the name"
            field(pick, LOW, "a line in large print, but $doubt")
        }
    }
}

/**
 * The row without its lines that are more than [STANDS_OUT] times smaller than its tallest, if that is at least
 * [large] and what is left may be a name; otherwise the row as it is. A logo's box can reach down into the line below
 * it, such as the first line of a slogan, which then joins the logo's row but is no part of the name.
 */
private fun Row.largestPrint(layout: Layout, large: Double): Row {
    val tallest = lines.maxOf(layout::textHeight)
    val kept = lines.filter { STANDS_OUT * layout.textHeight(it) >= tallest }
    if (large <= 0 || tallest < large || kept.size == lines.size) return this
    return Row(index, kept, colonDecimals).takeIf { it.mayBeName() } ?: this
}

/**
 * The name as printed: OCR's 0 for O ([zeroesForO]), which [mayBeName] lets through, is O's in the case of the letter
 * after the run, or else of the one before it, except that the first is a capital at the start of a word, as a 0 is as
 * tall as a capital; and the space that OCR puts before the apostrophe of "Beispiel's" is gone.
 */
private fun cleaned(name: String) = zeroesForO.replace(name) { match ->
    val before = name.getOrNull(match.range.first - 1)?.takeIf { it.isLetter() }
    val after = name.getOrNull(match.range.last + 1)?.takeIf { it.isLetter() }
    val o = if ((after ?: before ?: 'O').isUpperCase()) "O" else "o"
    (if (before == null) "O" else o) + o.repeat(match.value.length - 1)
}.replace(spacedApostrophe, "$1")

// "Beispiel 's", but not "Fish 'n' Chips" or "Hotel 's-Hertogenbosch".
private val spacedApostrophe = Regex("(?<=\\p{L})\\s+(['’][sS])(?![\\p{L}-])")

/**
 * Whether the row may be a name: letters, with no number, as an address, a phone, VAT or slip number, a date or a
 * time has, no quantity in front, as an item has, no comma, as "Street, Town" has, no web or mail address, no
 * currency, and none of the words that label a total, tax, card payment or opening hours, or name the kind of
 * receipt, a greeting, the staff or take-away. Zeroes beside letters are OCR's 0 for O ([zeroesForO]), as in
 * "0STERIA" or "B00KSHOP", and count as letters; one more digit glued to letters may be another misread letter. A
 * `*` or `#` is a digit masked in a misread report.
 */
private fun Row.mayBeName(): Boolean {
    val text = zeroesForO.replace(text) { "O".repeat(it.value.length) }
    // The words with those O's, so that "ST0RN0" is the stop word "storno"; a quantity "0x" keeps its digit.
    val words = normalize(text)
    val letters = text.count { it.isLetter() }
    return letters >= 2 && 2 * letters >= text.count { !it.isWhitespace() } &&
        text.count { it.isDigit() } <= 1 && !number.containsMatchIn(text) && ',' !in text &&
        !quantity.containsMatchIn(normalized) && !web.containsMatchIn(normalized) &&
        !receiptWord.containsMatchIn(words) && !hasCurrencySign() &&
        listOf(strongTotal, total, subtotal, tax, card, openingHours, notName).none { words in it }
}

// A digit masked as a star or hash, or one with letters on neither side.
private val number = Regex("[*#]|(?<!\\p{L})\\d(?!\\p{L})")

// An item's quantity, as in "1x Currywurst", whose price may stand on the next row.
private val quantity = Regex("^\\s*\\d+ ?[x×](?!\\p{L})")

// "www.beispiel.ch", "beispiel.de", "info@beispiel.ch". "GmbH & Co.KG" without a space after the dot matches too,
// which loses a name rather than reading a wrong one.
private val web = Regex("www|https?:|@|\\p{L}\\.(?:com|net|org|[a-z]{2})(?!\\p{L})")

// German words for a receipt or its copy, alone or in compounds: "Rechnung", "Zwischenrechnung", "Kundenkopie".
private val receiptWord = Regex("(?:rechnung|quittung|beleg|kopie)(?!\\p{L})")

// Left out of [keywordWords], so that the misread report masks as before; it hides the shop's name anyway.
private val notName = Keywords(
    // The kind of receipt.
    "kassenbon", "kassenzettel", "kassabon", "receipt", "invoice", "facture", "ticket", "recu", "scontrino",
    "ricevuta", "fattura", "documento commerciale", "factura", "recibo", "fatura", "talao", "factuur", "kwitantie",
    "bonnetje", "paragon fiskalny", "faktura", "rachunek", "uctenka", "pokladni doklad", "danovy doklad",
    "pokladnicny doklad", "nyugta", "szamla", "bon fiscal", "chitanta", "kvitto", "kvittering", "kvittun", "kuitti",
    "lasku", "tsekk", "kviitung", "arve", "ceks", "kvits", "rekins", "kvitas", "saskaita", "cekis", "racun",
    "vendita o prestazione", "bar verkauf", "bestellung",
    // Copies and cancellations.
    "duplikat", "copy", "duplicate", "reprint", "copie", "duplicata", "copia", "duplicado", "kopia", "storno",
    "void",
    // Greetings.
    "willkommen", "welcome", "bienvenue", "benvenuti", "benvenuto", "bienvenido", "bienvenidos", "bem vindo", "welkom",
    "witamy", "vitejte", "vitajte", "udvozoljuk", "bine ati venit", "valkommen", "velkommen", "tervetuloa",
    "tere tulemast", "dobrodosli", "velkomin", "danke", "vielen dank", "thank you", "thanks", "merci", "grazie",
    "gracias", "obrigado", "bedankt", "dziekujemy", "dekujeme", "kiitos",
    "gruezi", "hallo", "hello", "bonjour",
    // The staff, whose names are no shop's.
    "bediente", "bedient", "bedienung", "kassierer", "kassiererin", "cashier", "served by", "server", "serveur",
    "caissier", "caissiere", "cassiere", "cameriere", "cajero", "camarero", "operator", "operatore",
    // How the order is served, which fast food receipts print large.
    "take away", "eat in", "dine in", "zum mitnehmen", "a emporter", "sur place", "da asporto", "para llevar",
)
