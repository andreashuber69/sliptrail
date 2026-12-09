package ledger.receipt.core.parser

/**
 * Reads date, time, total and currency from a receipt's recognized lines, in any order. Pass
 * [OcrLine.stack] for text without positions; labels and amounts on separate lines then pair up
 * only if they happen to be on the same text line.
 */
fun parseReceipt(lines: List<OcrLine>): ParsedReceipt {
    val rows = layoutRows(lines).mapIndexed(::Row)
    val currency = findCurrency(rows)
    val date = findDate(rows)
    return ParsedReceipt(
        date = date?.field,
        time = findTime(rows, date),
        total = findTotal(rows, currency?.value),
        currency = currency,
    )
}
