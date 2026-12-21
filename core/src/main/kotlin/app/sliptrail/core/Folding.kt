package app.sliptrail.core

import java.text.Normalizer

/**
 * [text] as it is compared where case and accents do not count: without the spaces around it, accents or case, so that
 * " CAFÉ Ärzte" and "cafe arzte" are the same. Letters that do not decompose are spelled out, as "Straße" and "STRASSE"
 * or "Øl" and "Ol" are the same.
 */
fun folded(text: String): String {
    val out = StringBuilder(text.length)
    for (c in Normalizer.normalize(text.trim(), Normalizer.Form.NFD)) {
        if (Character.getType(c) == Character.NON_SPACING_MARK.toInt()) continue
        val lower = c.lowercaseChar()
        val spelled = SPELLED[lower]
        if (spelled != null) out.append(spelled) else out.append(lower)
    }
    return out.toString()
}

private val SPELLED = mapOf(
    'ß' to "ss", 'æ' to "ae", 'œ' to "oe", 'ø' to "o", 'ł' to "l", 'đ' to "d", 'ð' to "d", 'þ' to "th", 'ı' to "i",
)
