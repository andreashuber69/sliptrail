package ledger.receipt.core.parser

import java.math.BigDecimal
import ledger.receipt.core.fractionDigits
import ledger.receipt.core.parser.Confidence.HIGH
import ledger.receipt.core.parser.Confidence.LOW
import ledger.receipt.core.parser.Confidence.MEDIUM

/**
 * Finds the total: the amount on a row labelled as the amount to pay, preferring one that another
 * part of the receipt confirms (cash minus change, a card payment, a subtotal, the items' sum, or
 * a second total row), then the clearer label, then the lower row. Without a labelled row, it
 * falls back to the payments, then to the largest amount.
 */
internal fun findTotal(rows: List<Row>, currency: String?): Field<BigDecimal>? {
    val total = readTotal(rows, currency) ?: return null
    // "12.500 KWD" is twelve and a half dinars, but three digits after a point are read as thousands.
    val thousandths = currency != null && fractionDigits(currency) == 3 && total.value.scale() <= 0
    val reason = "${total.evidence.reason}; a whole amount in a currency with three decimals, maybe read as thousands"
    return if (thousandths) total.copy(confidence = LOW, evidence = total.evidence.copy(reason = reason)) else total
}

private fun readTotal(rows: List<Row>, currency: String?): Field<BigDecimal>? {
    val integers = printsWholeUnits(currency) || rows.none { row -> row.tokens.amounts.any { it.hasCents } }
    fun amountOf(row: Row) = row.amount(integers || row.hasCurrencySign())

    val candidates = rows.filter { it.totalStrength > 0 }.mapNotNull { row ->
        val amount = amountOf(row)
        val below = rows.getOrNull(row.index + 1)?.takeIf { it.isUnlabelled && it.isBareAmount() }
        when {
            amount != null -> Candidate(listOf(row), amount, row.totalStrength)
            // The amount printed under its label, as some receipts do in large type.
            below != null -> amountOf(below)?.let { Candidate(listOf(row, below), it, row.totalStrength) }
            else -> null
        }
    }.filter { it.amount.signum() > 0 }

    val paid = rows.filter { it.isCash }.mapNotNull(::amountOf).lastOrNull()
    val change = rows.filter { it.isChange }.mapNotNull(::amountOf).lastOrNull()
    val cash = paid?.let { if (change == null) it else it - change }
    val card = rows.filter { it.isCard && !it.isCash }.mapNotNull(::amountOf)
    val subtotals = rows.filter { it.isSubtotal }.mapNotNull(::amountOf)

    fun confirmations(c: Candidate): List<String> = buildList {
        if (cash same c.amount) add(if (change == null) "cash paid" else "cash minus change")
        if (card.any { it same c.amount }) add("card payment")
        if (subtotals.any { it same c.amount }) add("subtotal")
        val items = rows.take(c.row.index).mapNotNull { it.itemAmount(integers) }
        if (items.isNotEmpty() && items.fold(BigDecimal.ZERO, BigDecimal::add) same c.amount) {
            add("sum of ${items.size} item${if (items.size == 1) "" else "s"}")
        }
        if (candidates.any { it.row != c.row && it.amount same c.amount }) add("second total row")
    }

    val ranked = candidates.map { it to confirmations(it) }.sortedWith(
        compareByDescending<Pair<Candidate, List<String>>> { it.second.isNotEmpty() }
            .thenByDescending { it.first.strength }
            .thenByDescending { it.first.row.index },
    )
    ranked.firstOrNull()?.let { (best, confirmedBy) ->
        val rivals = ranked.any { it.first.strength == best.strength && !(it.first.amount same best.amount) }
        val confidence = when {
            confirmedBy.isNotEmpty() -> HIGH
            rivals -> LOW
            else -> MEDIUM
        }
        val label = strongTotal.find(best.row.normalized) ?: total.find(best.row.normalized)
        val checks = confirmedBy.takeIf { it.isNotEmpty() }?.joinToString(prefix = "; matches ").orEmpty()
        return Field(best.amount, confidence, Evidence(best.rows.flatMap { it.lines }, "labelled “$label”$checks"))
    }

    fun fallback(row: Row?, amount: BigDecimal?, confidence: Confidence, reason: String) =
        if (row == null || amount == null || amount.signum() <= 0) null
        else Field(amount, confidence, Evidence(row.lines, "no total row; $reason"))

    val largest = rows.filter { !it.isCash && !it.isChange && !it.isTax }
        .mapNotNull { row -> amountOf(row)?.let { row to it } }
        .maxByOrNull { it.second }
    val cardRow = rows.lastOrNull { it.isCard && !it.isCash && amountOf(it) != null }
    return fallback(rows.lastOrNull { it.isCash }, cash, if (change == null) LOW else MEDIUM, "cash paid minus change")
        ?: fallback(cardRow, card.lastOrNull(), MEDIUM, "card payment")
        ?: fallback(largest?.first, largest?.second, LOW, "largest amount")
}

/** A total-labelled row and its amount, which may be on the next row. */
private class Candidate(val rows: List<Row>, val amount: BigDecimal, val strength: Int) {
    val row get() = rows.first()
}

private infix fun BigDecimal?.same(other: BigDecimal) = this != null && compareTo(other) == 0

/** A row with one amount and at most a currency sign, unlike a column heading's next row, which is an item. */
private fun Row.isBareAmount() = tokens.amounts.size == 1 && text.count { it.isLetter() } <= 3
