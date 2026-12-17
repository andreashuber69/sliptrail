package app.sliptrail.scan

import app.sliptrail.core.parser.ParsedReceipt
import app.sliptrail.core.parser.mergePages
import app.sliptrail.data.ScanRecord

/**
 * The one reading of a receipt from its pages' readings in the order of the pages, null for a page that could not be
 * read; null if none could.
 */
fun mergedReading(pages: List<ParsedReceipt?>): ParsedReceipt? =
    if (pages.all { it == null }) null else mergePages(pages.map { it ?: ParsedReceipt(null, null, null, null) })

/**
 * What the review says about pages that could not be read, from the [failures] of each page in order (null where it was
 * read, else why not); null when every page was read.
 */
fun readingProblem(failures: List<String?>): String? = when {
    failures.all { it == null } -> null
    failures.all { it != null } -> "The receipt could not be read: ${failures.first()}. Fill in the fields yourself."
    else -> failures.withIndex().filter { it.value != null }.joinToString(" ") { "Page ${it.index + 1} could not be read: ${it.value}." }
}

/**
 * The record of the scan that the expense keeps, that of the first page that was read, and the number of that page counted
 * from 1; null if no page was read.
 */
fun recordOf(records: List<ScanRecord?>): Pair<ScanRecord, Int>? =
    records.withIndex().firstOrNull { it.value != null }?.let { it.value!! to it.index + 1 }
