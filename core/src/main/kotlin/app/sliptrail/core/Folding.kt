package app.sliptrail.core

import java.text.Normalizer

private val MARKS = Regex("\\p{M}+")

/**
 * [text] as it is compared where case and accents do not count: without the spaces around it, accents or case, so that
 * " CAFÉ Ärzte" and "cafe arzte" are the same. Letters that have no accent in Unicode, such as ø and ß, stay as they are.
 */
fun folded(text: String): String = MARKS.replace(Normalizer.normalize(text.trim(), Normalizer.Form.NFD), "").lowercase()
