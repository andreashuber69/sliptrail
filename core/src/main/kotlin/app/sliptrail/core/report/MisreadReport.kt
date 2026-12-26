package app.sliptrail.core.report

import app.sliptrail.core.parser.Field
import app.sliptrail.core.parser.OcrLine
import app.sliptrail.core.parser.parseReceipt
import java.time.LocalDate
import java.time.LocalTime

/** What the expense form holds for each field when the report is made; null for an empty one. */
class Entered(val date: LocalDate?, val time: LocalTime?, val total: String?, val currency: String?)

/**
 * A report of a receipt that was misread, to paste into an issue: what the parser makes of [lines] now, set against
 * what the user [entered], and the lines with names, long numbers, phone and tax numbers and IBANs masked (see [maskText]),
 * which become a fixture.
 * [scan] is a sentence on how the receipt was scanned: when, by which version of the app, and which photo was kept.
 */
fun misreadReport(lines: List<OcrLine>, entered: Entered, scan: String): String {
    val parsed = parseReceipt(lines)
    val masked = OcrLine.format(maskLines(lines))
    // A fence longer than any run of backticks in the text, so that the text can't end it.
    val fence = "`".repeat(maxOf(3, (Regex("`+").findAll(masked).maxOfOrNull { it.value.length } ?: 0) + 1))

    fun row(name: String, field: Field<*>?, entered: String?, mask: (String) -> String = { it }): String {
        val read = ((field?.value as? java.math.BigDecimal)?.toPlainString() ?: field?.value?.toString())?.let(mask)
        val numbers = field?.evidence?.lines.orEmpty().map { e -> lines.indexOfFirst { it === e } + 1 }.filter { it > 0 }.distinct().sorted()
        val why = field?.let { "${it.evidence.reason.english} (line${if (numbers.size == 1) "" else "s"} ${numbers.joinToString()})" }
        return "| $name | ${read ?: "none"} | ${entered?.let(mask) ?: "none"} | ${field?.confidence ?: ""} | ${why ?: ""} |"
    }

    return listOf(
        "$scan Letters of names are masked as x, numbers of $LONG_NUMBER or more digits, phone and tax numbers and IBANs as *.",
        "",
        "| | Parser read | Entered | Confidence | Why |",
        "| --- | --- | --- | --- | --- |",
        row("Date", parsed.date, entered.date?.toString()),
        row("Time", parsed.time, entered.time?.toString()),
        row("Total", parsed.total, entered.total, ::maskTotal),
        row("Currency", parsed.currency, entered.currency),
        "",
        "Recognized lines, `left top right bottom angle|text`:",
        "",
        "${fence}text",
        masked,
        fence,
        "",
    ).joinToString("\n")
}
