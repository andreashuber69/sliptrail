package app.sliptrail.core.parser

import app.sliptrail.core.parser.Confidence.LOW
import app.sliptrail.core.parser.Reason.Key

/**
 * Whether the picture of the PDF page, whose text layer this was read from, may show a better merchant: the layer holds no logo
 * that is drawn, and on Android 15 no print sizes, so that a name from it is a guess, unless it is a payment slip's payee.
 */
val ParsedReceipt.mayHaveLogo get() = merchant?.confidence.let { it == null || it == LOW } && !merchant.isPayee

/**
 * This reading of a PDF page's text layer with the merchant that OCR read in the lines of the page's [picture], where that is in
 * large print or a payment slip's payee; the first line that may be a name is no better a guess from the picture than from the
 * text. LOW like every name from a PDF: a letter's heading may be printed as large as a logo. A page whose text is sideways or
 * upside down changes nothing: a sideways line's box is as tall as its text is long, so that any long line would be large print.
 */
fun ParsedReceipt.withLogo(picture: List<OcrLine>): ParsedReceipt =
    if (uprightTurns(picture) != 0) this else withNameOf(parseReceipt(picture))

internal fun ParsedReceipt.withNameOf(picture: ParsedReceipt): ParsedReceipt {
    val logo = picture.merchant?.takeIf { merchant == null || it.evidence.reason.key != Key.NAME_FIRST_LINE }
    return if (logo == null) this else copy(merchant = logo.copy(confidence = LOW))
}
