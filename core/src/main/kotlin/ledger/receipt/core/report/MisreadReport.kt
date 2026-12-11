package ledger.receipt.core.report

import java.time.LocalDate
import java.time.LocalTime
import ledger.receipt.core.parser.Field
import ledger.receipt.core.parser.OcrLine
import ledger.receipt.core.parser.parseReceipt

/** What the expense form holds for each field when the report is made; null for an empty one. */
class Entered(val date: LocalDate?, val time: LocalTime?, val total: String?, val currency: String?)

/**
 * A report of a receipt that was misread, to paste into an issue: what the parser makes of [lines] now, set against
 * what the user [entered], and the lines with names, long numbers and IBANs masked (see [maskText]), which become a fixture.
 * [app] names the app's version. [shotLog] is the multi-shot log (see [shotLogLine]), which holds nothing from the receipt.
 */
fun misreadReport(lines: List<OcrLine>, entered: Entered, app: String, shotLog: List<String> = emptyList()): String {
    val parsed = parseReceipt(lines)
    val masked = OcrLine.format(maskLines(lines))
    // A fence longer than any run of backticks in the text, so that the text can't end it.
    val fence = "`".repeat(maxOf(3, (Regex("`+").findAll(masked).maxOfOrNull { it.value.length } ?: 0) + 1))

    fun row(name: String, field: Field<*>?, entered: String?): String {
        val read = (field?.value as? java.math.BigDecimal)?.toPlainString() ?: field?.value?.toString()
        val numbers = field?.evidence?.lines.orEmpty().map { e -> lines.indexOfFirst { it === e } + 1 }.filter { it > 0 }.distinct().sorted()
        val why = field?.let { "${it.evidence.reason} (line${if (numbers.size == 1) "" else "s"} ${numbers.joinToString()})" }
        return "| $name | ${read ?: "none"} | ${entered ?: "none"} | ${field?.confidence ?: ""} | ${why ?: ""} |"
    }

    return listOf(
        "App $app. Letters of names are masked as x, numbers of $LONG_NUMBER or more digits and IBANs as *.",
        "",
        "| | Parser read | Entered | Confidence | Why |",
        "| --- | --- | --- | --- | --- |",
        row("Date", parsed.date, entered.date?.toString()),
        row("Time", parsed.time, entered.time?.toString()),
        row("Total", parsed.total, entered.total),
        row("Currency", parsed.currency, entered.currency),
        "",
        "Recognized lines, `left top right bottom angle|text`:",
        "",
        "${fence}text",
        masked,
        fence,
        "",
    ).plus(
        if (shotLog.isEmpty()) emptyList() else listOf(
            "Multi-shot scans, oldest first. Scores are HIGH fields/missing fields; a part that differed shows how many shots read what the kept shot read:",
            "",
            "```text",
            shotLog.joinToString("\n"),
            "```",
            "",
        ),
    ).joinToString("\n")
}
