package app.sliptrail.core

import java.text.Normalizer

/**
 * A run of zeroes beside a letter, with no other digit beside it: OCR's 0 for O, as in "R0ma" or "B00kshop". Names
 * almost never hold a zero, so the parser reads such a run in a merchant's name as O, and [folded] as o.
 */
internal val zeroesForO = Regex("(?<=\\p{L})0+(?!\\d)|(?<!\\d)0+(?=\\p{L})")

/**
 * [text] as it is compared where case and accents do not count, as merchants are by the category default, the stored
 * spelling and the duplicate check, and words by the search: without the spaces around it, accents or case, so that
 * " CAFÉ Ärzte" and "cafe arzte" are the same. Letters that do not decompose are spelled out, as "Straße" and "STRASSE"
 * or "Øl" and "Ol" are the same, and OCR's 0 for O beside letters (see [zeroesForO]) is an o, as "R0ma" and "Roma" are.
 */
fun folded(text: String): String {
    val out = StringBuilder(text.length)
    for (c in Normalizer.normalize(text.trim(), Normalizer.Form.NFD)) {
        if (Character.getType(c) == Character.NON_SPACING_MARK.toInt()) continue
        val lower = c.lowercaseChar()
        val spelled = SPELLED[lower]
        if (spelled != null) out.append(spelled) else out.append(lower)
    }
    return zeroesForO.replace(out) { "o".repeat(it.value.length) }
}

private val SPELLED = mapOf(
    'ß' to "ss", 'æ' to "ae", 'œ' to "oe", 'ø' to "o", 'ł' to "l", 'đ' to "d", 'ð' to "d", 'þ' to "th", 'ı' to "i",
)
