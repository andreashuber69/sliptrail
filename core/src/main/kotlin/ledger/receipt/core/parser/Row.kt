package ledger.receipt.core.parser

import java.math.BigDecimal

/**
 * One printed row of the receipt, with what its text says about it. With [colonDecimals], "12:50"
 * is an amount unless the row also has a date or a time label.
 */
internal class Row(val index: Int, val lines: List<OcrLine>, val colonDecimals: Boolean = false) {
    val text = lines.joinToString("   ") { it.text }
    val normalized = normalize(text)
    val tokens = tokenize(text, timesAsAmounts = colonDecimals && normalized !in timeLabel)

    val isSubtotal = normalized in subtotal
    val isChange = normalized in change
    val isCash = !isChange && normalized in cash
    val isCard = normalized in card
    private val labelsTotal = normalized in strongTotal || normalized in total
    private val isNotTotal = normalized in notTotal

    // "inkl. MwSt" on a total row belongs to the total. A percentage alone may be part of an item's
    // name ("Milch 3,5%"), but with two or more amounts the row is a line of the VAT table.
    val isTax = (if (labelsTotal) withoutIncluded(normalized) else normalized) in tax ||
        tokens.hasPercent && tokens.amounts.count { it.hasCents } >= 2

    /**
     * How clearly the row labels the amount to pay: 3 for "zu zahlen" and the like, 2 for "Summe",
     * 1 for a label on a table row with three or more amounts, such as the VAT table's last row,
     * 0 if not at all.
     */
    val totalStrength = when {
        isSubtotal || isChange || isNotTotal -> 0
        normalized in strongTotal -> 3
        labelsTotal && !isTax && !isCash && !isCard -> 2
        else -> 0
    }.let { if (tokens.amounts.count { a -> a.hasCents } >= 3) minOf(it, 1) else it }

    /** Labelled as a total, subtotal or payment. */
    val isMoneyRow get() = totalStrength > 0 || isSubtotal || isCash || isCard || isChange

    /** Has no label that says what its amount is. */
    val isUnlabelled = totalStrength == 0 && !isSubtotal && !isChange && !isCash && !isCard && !isTax && !isNotTotal

    /**
     * The row's amount: its rightmost one with cents, or, where [integers] are allowed, a rightmost
     * whole number that ends the row, so that a postcode or a quantity doesn't count.
     */
    /** The last amount with cents, or a whole one at the end of the row if [integers] are allowed. */
    fun amount(integers: Boolean) = tokens.amounts.lastOrNull { it.hasCents || integers && endsRow(it) }?.value

    /** Whether at most a currency sign or a tax class follows the amount on its row. */
    fun endsRow(amount: Amount) = rowEnd.matches(text.substring(amount.range.last + 1))

    /**
     * An item's amount, for checking a total against the sum of the items above it. Discounts
     * count, savings notes don't.
     */
    fun itemAmount(integers: Boolean): BigDecimal? {
        if (tokens.dates.isNotEmpty() || tokens.times.isNotEmpty()) return null
        val unitPrice = quantity.find(text)?.range
        if (unitPrice != null && tokens.amounts.none { it.hasCents && it.range.first > unitPrice.last }) return null
        val amount = amount(integers) ?: return null
        return amount.takeIf { isUnlabelled || isNotTotal && amount.signum() < 0 }
    }
}

// What may follow a whole-number amount at the end of a row: a currency sign or a tax class.
private val rowEnd = Regex("\\s*[\\p{L}€£]{0,3}[.:*-]?\\s*")

/** The units that may stand between a quantity's number and its "x" or "@". */
internal val units = listOf("kg", "g", "l", "st", "stk", "pcs", "szt", "ks", "db")

// "2 x 1,49" or "1,104 kg @ £0.86": a unit price. Without an amount after it, the item's amount is on another row.
private val quantity = Regex("(?<=\\d|\\d ?(?:${units.joinToString("|")})) ?[xX*×@] ?[€£]?\\d+[.,]\\d\\d(?!\\d)")

/**
 * Whether the receipt writes cents after a colon, as Swedish receipts may: a price such as "49:50"
 * that can't be a time, or a total, subtotal, cash or change row whose only number looks like a
 * time. "24:00", which is midnight in opening hours, and a card row's time, as in "Kartenzahlung
 * 18:22", count only on a Swedish receipt.
 */
internal fun usesColonDecimals(rows: List<Row>): Boolean {
    val swedish by lazy { looksSwedish(rows.joinToString("\n") { it.text }) }
    return rows.any { row ->
        val tokens = row.tokens
        // "49:50" can't be a time, but "24:00" may be midnight, as in opening hours.
        tokens.amounts.any { it.colon && (it.value.abs().toInt() != 24 || swedish) } ||
            row.isMoneyRow && tokens.dates.isEmpty() && tokens.times.isNotEmpty() &&
            tokens.amounts.none { it.hasCents } && (!row.isCard || swedish)
    }
}
