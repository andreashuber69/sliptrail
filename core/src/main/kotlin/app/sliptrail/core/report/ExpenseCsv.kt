package app.sliptrail.core.report

import app.sliptrail.core.Share
import app.sliptrail.core.fractionDigits
import java.io.File
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.io.Writer
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.format.DateTimeFormatter
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** What separates the cells of a CSV file: spreadsheets in countries with a decimal comma expect the semicolon. */
enum class CsvDelimiter(val char: Char, val label: String) {
    COMMA(',', "Comma"),
    SEMICOLON(';', "Semicolon"),
}

/** The CSV's name inside the ZIP that [writeCsvZip] makes. */
const val CSV_ENTRY = "expenses.csv"

private val HEADER = listOf(
    "Date", "Time", "Merchant", "Category", "Tags", "Comment", "Receipt amount", "Receipt currency", "Share", "Rate", "Account amount",
    "Account currency",
)

// A spreadsheet runs a text cell that starts with one of these as a formula, and OCR text can start that way.
private const val FORMULA_START = "=+-@\t\r\n"

private val TIME = DateTimeFormatter.ofPattern("HH:mm")

/** The photo of page [page] (from 0) of the expense in [row], by the name it has in the ZIP of [writeCsvZip]. */
fun csvPhotoName(row: ReportRow, page: Int) = "photos/${row.number}-${page + 1}.jpg"

/**
 * Writes the rows of [report] to [out] as CSV in UTF-8 with a byte-order mark, so that Excel reads umlauts, and closes
 * it: one line per expense, oldest first, under a header. The amounts are the ones of the PDF: the receipt's total, and
 * the share that counts in the account's currency, empty while the rate is pending, so that the last column adds up to
 * the report's total. The share is a decimal because a spreadsheet turns "1/3" into a date.
 */
fun writeCsv(report: ExpenseReport, delimiter: CsvDelimiter, out: OutputStream) {
    OutputStreamWriter(out, Charsets.UTF_8).buffered().use { writeRows(report, delimiter, null, it) }
}

/** What [writeCsvZip] put in the ZIP: [missingPhotos] are pages whose file is gone, unreadable or outside the files directory. */
data class CsvZipContents(val photos: Int, val missingPhotos: Int)

/**
 * Writes a ZIP to [out] and closes it: [CSV_ENTRY] as [writeCsv] makes it plus a column "Photos" that names the pages of
 * each expense, then these photos as `photos/<expense number>-<page>.jpg` (see [csvPhotoName]). A page that is missing
 * is left out of the column and counted. The photos are streamed one at a time from [filesDir], which the pages' paths
 * are relative to.
 */
fun writeCsvZip(report: ExpenseReport, delimiter: CsvDelimiter, filesDir: File, out: OutputStream): CsvZipContents {
    val root = filesDir.normalize()
    val files = report.rows.associateWith { row ->
        row.expense.pages.mapIndexedNotNull { index, page ->
            root.resolve(page.path).normalize().takeIf { it.startsWith(root) && it.isFile }?.let { csvPhotoName(row, index) to it }
        }
    }
    val missing = report.rows.sumOf { it.expense.pages.size } - files.values.sumOf { it.size }
    ZipOutputStream(out).use { zip ->
        zip.putNextEntry(ZipEntry(CSV_ENTRY))
        val writer = OutputStreamWriter(zip, Charsets.UTF_8)
        writeRows(report, delimiter, { row -> files.getValue(row).map { it.first } }, writer)
        writer.flush()
        zip.closeEntry() // setLevel applies to the next entries, but on Android 13 it broke the one still open
        zip.setLevel(Deflater.NO_COMPRESSION) // JPEG does not shrink any more
        for ((name, file) in files.values.flatten()) {
            zip.putNextEntry(ZipEntry(name))
            file.inputStream().use { it.copyTo(zip) }
        }
    }
    return CsvZipContents(files.values.sumOf { it.size }, missing)
}

/** The lines of the CSV; a [photoNames] gives the extra column "Photos" with the names it returns for a row. */
private fun writeRows(report: ExpenseReport, delimiter: CsvDelimiter, photoNames: ((ReportRow) -> List<String>)?, out: Writer) {
    val separator = delimiter.char
    fun line(cells: List<String>) = out.write(cells.joinToString(separator.toString()) { cell(it, separator) } + "\r\n")
    out.write('\uFEFF'.code)
    line(HEADER + listOfNotNull("Photos".takeIf { photoNames != null }))
    for (row in report.rows) {
        val expense = row.expense
        val sameCurrency = expense.currency == report.currency
        line(
            listOf(
                expense.date.toString(),
                expense.time?.format(TIME).orEmpty(),
                guard(expense.merchant),
                guard(expense.category.orEmpty()),
                guard(expense.tags.joinToString(", ")),
                guard(expense.comment),
                plain(expense.amountMinor, expense.currency),
                expense.currency,
                shareText(expense.share),
                if (sameCurrency) "" else expense.rate?.stripTrailingZeros()?.toPlainString().orEmpty(),
                row.convertedMinor?.let { plain(it, report.currency) }.orEmpty(),
                report.currency,
            ) + listOfNotNull(photoNames?.invoke(row)?.joinToString(" ")),
        )
    }
}

private fun plain(minor: Long, currency: String) = BigDecimal.valueOf(minor, fractionDigits(currency)).toPlainString()

private fun shareText(share: Share) =
    BigDecimal(share.numerator).divide(BigDecimal(share.denominator), 4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

/** [text] with an apostrophe in front if a spreadsheet would run it as a formula: it starts, after spaces, with one of [FORMULA_START]. */
private fun guard(text: String) = if (text.firstOrNull { it != ' ' }?.let { it in FORMULA_START } == true) "'$text" else text

/** [text] as a cell: in quotes, with the quotes doubled, if it holds the separator, a quote or a line break. */
private fun cell(text: String, separator: Char): String =
    if (text.any { it == separator || it == '"' || it == '\r' || it == '\n' }) "\"${text.replace("\"", "\"\"")}\"" else text
