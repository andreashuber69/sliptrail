package app.sliptrail.core.parser

import java.time.LocalDate

/**
 * Reads date, time, total, currency and merchant from a receipt's recognized lines, in any order. Pass
 * [OcrLine.stack] for text without positions; labels and amounts on separate lines then pair up
 * only if they happen to be on the same text line. No date after [today] is taken as the receipt's.
 */
fun parseReceipt(lines: List<OcrLine>, today: LocalDate = LocalDate.now()): ParsedReceipt {
    val layout = layoutRows(lines)
    val rows = layout.rows.mapIndexed(::Row).let { rows ->
        if (usesColonDecimals(rows)) layout.rows.mapIndexed { i, row -> Row(i, row, colonDecimals = true) } else rows
    }
    val currency = findCurrency(rows)
    val date = findDate(rows, today)
    return ParsedReceipt(
        date = date?.field,
        time = findTime(rows, date),
        total = findTotal(rows, currency?.value),
        currency = currency,
        merchant = findMerchant(rows, layout).let { if (it?.confidence == Confidence.MEDIUM) it else findPayee(layout) ?: it },
    )
}
