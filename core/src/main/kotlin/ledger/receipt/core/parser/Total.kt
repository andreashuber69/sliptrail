package ledger.receipt.core.parser

import java.math.BigDecimal
import kotlin.math.abs
import ledger.receipt.core.fractionDigits
import ledger.receipt.core.parser.Confidence.HIGH
import ledger.receipt.core.parser.Confidence.LOW
import ledger.receipt.core.parser.Confidence.MEDIUM

/**
 * Finds the total: the amount on a row labelled as the amount to pay, preferring one that another
 * part of the receipt confirms (cash minus change, a card payment, a subtotal, the items' sum, or
 * a second total row), then the clearer label, then the lower row. Without a labelled row, it
 * falls back to the payments (cash minus change is sure if a subtotal row says the same), then to
 * the largest amount. On a receipt that also shows amounts in another currency than [currency], as
 * a transfer or conversion does, only those in [currency] count, and of those that nothing
 * confirms (one item doesn't: a fee total matches its fee) the largest comes before the lower row,
 * since fees and conversions make the amounts that follow the first smaller.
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

    val all = rows.filter { it.totalStrength > 0 }.mapNotNull { row ->
        val amount = amountOf(row)
        val below = amountBelow(row, rows.getOrNull(row.index + 1))
        when {
            amount != null -> Candidate(listOf(row), amount, row.totalStrength)
            // The amount printed under its label, as some receipts do in large type.
            below != null -> amountOf(below)?.let { Candidate(listOf(row, below), it, row.totalStrength) }
            else -> null
        }
    }.filter { it.amount.signum() > 0 }
    // An amount in another currency than the receipt's is no total, unless every amount is.
    val own = all.filter { currency == null || it.codes.isEmpty() || currency in it.codes }
    val candidates = own.ifEmpty { all }
    val others = if (own.isEmpty()) emptyList() else all - own.toSet()
    // The row of an amount under a label belongs to the label, not to the items that a later total adds up.
    val underLabels = all.flatMap { it.rows.drop(1) }.map { it.index }.toSet()

    val paid = rows.filter { it.isCash }.mapNotNull(::amountOf).lastOrNull()
    val change = rows.filter { it.isChange }.mapNotNull(::amountOf).lastOrNull()
    val cash = paid?.let { if (change == null) it else it - change }
    val card = rows.filter { it.isCard && !it.isCash }.mapNotNull(::amountOf)
    val subtotals = rows.filter { it.isSubtotal }.mapNotNull(::amountOf)

    fun confirmations(c: Candidate): List<String> = buildList {
        if (cash same c.amount) add(if (change == null) "cash paid" else "cash minus change")
        if (card.any { it same c.amount }) add("card payment")
        if (subtotals.any { it same c.amount }) add("subtotal")
        val items = rows.take(c.row.index).filter { it.index !in underLabels }.mapNotNull { it.itemAmount(integers) }
        if (items.isNotEmpty() && items.fold(BigDecimal.ZERO, BigDecimal::add) same c.amount) {
            add(if (items.size == 1) ONE_ITEM else "sum of ${items.size} items")
        }
        if (candidates.any { it.row != c.row && it.amount same c.amount }) add("second total row")
    }

    // On a receipt in several currencies a fee total matches its one fee, so one item confirms nothing there.
    fun ranks(confirmedBy: List<String>) = confirmedBy.any { others.isEmpty() || it != ONE_ITEM }
    val ranked = candidates.map { it to confirmations(it) }.sortedWith(
        compareByDescending<Pair<Candidate, List<String>>> { ranks(it.second) }
            .thenByDescending { it.first.strength }
            // Only reached for candidates that are both confirmed or both not.
            .thenComparator { a, b ->
                if (others.isEmpty() || ranks(a.second)) b.first.row.index - a.first.row.index
                else b.first.amount.compareTo(a.first.amount)
            },
    )
    ranked.firstOrNull()?.let { (best, confirmedBy) ->
        val rivals = ranked.any { it.first.strength == best.strength && !(it.first.amount same best.amount) }
        val confidence = when {
            confirmedBy.isNotEmpty() -> HIGH
            rivals || others.isNotEmpty() -> LOW
            else -> MEDIUM
        }
        val label = strongTotal.find(best.row.normalized) ?: total.find(best.row.normalized)
        val checks = confirmedBy.takeIf { it.isNotEmpty() }?.joinToString(prefix = "; matches ").orEmpty()
        val ignored = others.flatMap { it.codes }.distinct().takeIf { it.isNotEmpty() }
            ?.joinToString(prefix = "; ignoring amounts in ").orEmpty()
        return Field(best.amount, confidence, Evidence(best.rows.flatMap { it.lines }, "labelled “$label”$checks$ignored"))
    }

    fun fallback(row: Row?, amount: BigDecimal?, confidence: Confidence, reason: String) =
        if (row == null || amount == null || amount.signum() <= 0) null
        else Field(amount, confidence, Evidence(row.lines, "no total row; $reason"))

    val largest = rows.filter { !it.isCash && !it.isChange && !it.isTax }
        .mapNotNull { row -> amountOf(row)?.let { row to it } }
        .maxByOrNull { it.second }
    val cardRow = rows.lastOrNull { it.isCard && !it.isCash && amountOf(it) != null }
    val confirmed = cash != null && subtotals.any { it same cash }
    return fallback(
        rows.lastOrNull { it.isCash }, cash, if (confirmed) HIGH else if (change == null) LOW else MEDIUM,
        "cash paid minus change" + if (confirmed) "; matches subtotal" else "",
    )
        ?: fallback(cardRow, card.lastOrNull(), MEDIUM, "card payment")
        ?: fallback(largest?.first, largest?.second, LOW, "largest amount")
}

private const val ONE_ITEM = "sum of 1 item"

/** A total-labelled row and its amount, which may be on the next row. */
private class Candidate(val rows: List<Row>, val amount: BigDecimal, val strength: Int) {
    val row get() = rows.first()

    /** The currencies that the row of the amount shows. */
    val codes get() = rows.last().currencyCodes(underLabel = rows.size > 1)
}

/**
 * The amount printed under a label: the [next] row, if it is only an amount. Where the receipt has
 * columns, a line of another column may share that row, and then it is the row's first line, if that
 * is an amount that starts where the label's line does.
 */
private fun amountBelow(row: Row, next: Row?): Row? {
    if (next == null) return null
    if (next.isUnlabelled && next.isBareAmount()) return next
    if (next.lines.size < 2) return null
    val label = row.lines.firstOrNull { normalize(it.text).let { text -> text in strongTotal || text in total } }
        ?: row.lines.first()
    // Only the row's first line: under a column heading such as "Total", an item's name stands left of its price.
    return Row(next.index, listOf(next.lines.first()), next.colonDecimals).takeIf {
        it.isUnlabelled && it.isBareAmount() && abs(it.lines.single().box.left - label.box.left) <= label.box.height
    }
}

private infix fun BigDecimal?.same(other: BigDecimal) = this != null && compareTo(other) == 0

/** A row with one amount and at most a currency sign, unlike a column heading's next row, which is an item. */
private fun Row.isBareAmount() = tokens.amounts.size == 1 && text.count { it.isLetter() } <= 3
