package ledger.receipt.ocr

import java.net.Socket

/**
 * Diagnostic only, not for merging: the OCR service in a normal process, to tell whether ML Kit
 * crashes because of isolation. Runs ML Kit only while the app has no network access at all.
 */
class ComparisonOcrService : OcrService() {
    override fun mayRunMlKit() = runCatching { Socket().use { it.bind(null) } }.isFailure
}
