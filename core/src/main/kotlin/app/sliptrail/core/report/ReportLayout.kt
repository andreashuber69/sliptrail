package app.sliptrail.core.report

import app.sliptrail.core.formatMoney
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/** A paper format, in points (1/72 inch), the unit of everything below. */
enum class PaperSize(val width: Float, val height: Float, private val unit: MarginUnit) {
    A4(595f, 842f, MarginUnit.Millimeter),
    Letter(612f, 792f, MarginUnit.Inch),
    ;

    /** The usual margin, which word processors give a new document: 25 mm on A4, 1 in on Letter. */
    val defaultMargin get() = unit.points(unit.default)

    /** The margins to pick from, smallest first, [defaultMargin] among them. The widest still leaves the table's note column room. */
    val marginChoices get() = unit.choices.map(unit::points)

    /** [margin] in this paper's unit, such as "25 mm" or "0.75 in". */
    fun marginText(margin: Float, locale: Locale): String =
        NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 }.format(margin / unit.points(1f)) + " " + unit.symbol

    companion object {
        /** The countries where CLDR lists Letter as the usual paper; everywhere else it is A4. */
        private val LETTER_COUNTRIES = setOf("BZ", "CA", "CL", "CO", "CR", "GT", "MX", "NI", "PA", "PH", "PR", "SV", "US", "VE")

        fun defaultFor(locale: Locale) = if (locale.country in LETTER_COUNTRIES) Letter else A4
    }
}

/** The unit that margins are given in on a paper, and the choices in it. */
private enum class MarginUnit(val symbol: String, private val perUnit: Float, val default: Float, val choices: List<Float>) {
    Millimeter("mm", 72f / 25.4f, 25f, listOf(10f, 15f, 20f, 25f, 30f)),
    Inch("in", 72f, 1f, listOf(0.5f, 0.75f, 1f, 1.25f)),
    ;

    fun points(amount: Float) = amount * perUnit
}

/** The empty border of a page, in points: [horizontal] at the left and right edge, [vertical] at the top and bottom. */
data class Margins(val horizontal: Float, val vertical: Float)

enum class TextStyle(val size: Float, val bold: Boolean = false, val italic: Boolean = false) {
    Title(16f, bold = true),
    Bold(9f, bold = true),
    Body(9f),
    Italic(9f, italic = true),
    Small(8f),
}

/** The width of [text] in points; the renderer measures with the font it draws with. */
fun interface TextMeasurer {
    fun width(text: String, style: TextStyle): Float
}

/** What a page shows. Text sits on [DrawText.baseline] and starts at [DrawText.x], or ends there if right-aligned. */
sealed interface Draw

data class DrawText(val text: String, val x: Float, val baseline: Float, val style: TextStyle, val rightAligned: Boolean = false) : Draw

data class DrawRule(val y: Float, val left: Float, val right: Float, val heavy: Boolean = false) : Draw

/**
 * The photo in the file at [path] (relative to the app's files directory), scaled to the box. A photo with a [fullPage]
 * to itself is drawn larger than one of two, and wants more pixels.
 */
data class DrawPhoto(
    val path: String,
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val fullPage: Boolean = false,
) : Draw

class ReportPage(val draws: List<Draw>)

/** The size of a photo file in pixels. */
data class PhotoSize(val width: Int, val height: Int) {
    val aspect get() = width.toFloat() / height
}

private const val LINE = 11.5f
private const val MAX_NOTE_LINES = 6

private const val CONVERTED_WIDTH = 66f

/** The widest an amount in the amount column is set; longer ones get an ellipsis. */
private const val AMOUNT_WIDTH = 66f

private const val GUTTER = 16f

/** The comment under a photo is set small, and cut short with an ellipsis after this many lines. */
private const val MAX_PHOTO_COMMENT_LINES = 3
private const val COMMENT_GAP = 4f
private const val COMMENT_LINE = LINE - 1f

/** Where things go on a page of [width] by [height] points inside its [margins]; a [shareColumn] moves the amount to the left to make room. */
private class Grid(width: Float, height: Float, margins: Margins, shareColumn: Boolean) {
    val left = margins.horizontal
    val right = width - margins.horizontal
    val top = margins.vertical
    val bottom = height - margins.vertical

    /** The footer sits in the middle of the bottom margin. */
    val footer = height - margins.vertical / 2

    val dateX = left + 20f
    val noteX = dateX + 78f
    val photoTop = top + 16f

    // The columns right of the note keep their distance from the right margin, so a wider page gives the note more room.
    val shareRight = right - 126f
    val amountRight = right - if (shareColumn) 160f else 126f
    val noteRight = amountRight - AMOUNT_WIDTH - 6f
    val rateRight = right - 73f
    val rateDigitsRight = rateRight - 7f

    val fullWidth = right - left
    val cellWidth = (fullWidth - GUTTER) / 2

    /** The height of [lines] lines of comment below a photo, with the gap above them. */
    fun commentHeight(lines: Int) = if (lines == 0) 0f else COMMENT_GAP + lines * COMMENT_LINE

    /** The width of a photo of [aspect] in a cell of [cellWidth], which the cell's height, less the [comment] below the photo, may limit. */
    fun fitWidth(cellWidth: Float, aspect: Float, comment: Float) = min(cellWidth, (bottom - photoTop - comment) * aspect)

    /** The points that one pixel of a photo of [size] covers if it is as large as fits a cell [cellWidth] wide with a [comment] below. */
    fun pointsPerPixel(size: PhotoSize, cellWidth: Float, comment: Float) = fitWidth(cellWidth, size.aspect, comment) / size.width
}

private val TIME = DateTimeFormatter.ofPattern("HH:mm")

/**
 * Lays [report] out on pages of [paper] inside [margins]: a table with a repeated header row, the total, the totals by
 * category if there are any and the notes below them. If [photoSize] is given, two receipt photos to a page follow, in the report's
 * order, every page of a receipt with its number and page. A photo whose text would be too small to read at that size
 * gets a page of its own, if the page makes it larger. The expense's comment goes below its photo, which is scaled
 * down if there is no room left for it; the table then shows one line of it. [photoSize] returns a photo's size, or
 * null if it can't be read. Its words come from [texts], its numbers and dates from [locale].
 */
fun layoutReport(
    report: ExpenseReport,
    locale: Locale,
    paper: PaperSize,
    margins: Margins,
    created: LocalDate,
    measurer: TextMeasurer,
    photoSize: ((String) -> PhotoSize?)?,
    texts: ReportTexts,
): List<ReportPage> {
    // The share column only appears if some receipt is split, so that an ordinary report looks as before.
    val shareColumn = report.rows.any { !it.expense.share.isAll }
    val grid = Grid(paper.width, paper.height, margins, shareColumn)
    val pager = Pager(measurer, grid)
    val currency = report.currency

    fun tableHeader() {
        val base = pager.y + 10f
        pager.text("#", grid.left, base, TextStyle.Bold)
        pager.text(texts.date, grid.dateX, base, TextStyle.Bold)
        pager.text(texts.note, grid.noteX, base, TextStyle.Bold)
        pager.text(texts.amount, grid.amountRight, base, TextStyle.Bold, rightAligned = true)
        if (shareColumn) pager.text(texts.share, grid.shareRight, base, TextStyle.Bold, rightAligned = true)
        pager.text(texts.rate, grid.rateDigitsRight, base, TextStyle.Bold, rightAligned = true)
        pager.text(texts.inCurrency(currency), grid.right, base, TextStyle.Bold, rightAligned = true)
        pager.y += LINE + 5f
        pager.rule(pager.y, heavy = true)
        pager.y += 2f
    }

    pager.text(texts.title, grid.left, pager.y + 16f, TextStyle.Title)
    pager.y += 36f
    val header = listOfNotNull(
        texts.account(report.accountName, currency), report.owedTo?.let { texts.owedTo(it.name) }, texts.period(report.period.label(locale)),
        report.tag?.let(texts::tag), texts.created(created),
    )
    for (line in header) {
        pager.text(pager.fit(line, grid.right - grid.left, TextStyle.Body), grid.left, pager.y + 9f, TextStyle.Body)
        pager.y += LINE + 2f
    }
    pager.y += 10f
    tableHeader()

    if (report.rows.isEmpty()) {
        pager.text(texts.noExpenses, grid.left, pager.y + 16f, TextStyle.Italic)
        pager.y += 24f
    }
    for (row in report.rows) {
        val expense = row.expense
        // The table is the overview: a comment whose photo is in the report is cut to one line here and has its lines there.
        val onPhotoPage = photoSize != null && expense.pagesWithPhoto.isNotEmpty()
        // The merchant stands above the comment and the tags below it, each on one line; the comment keeps the lines that are left.
        val noteWidth = grid.noteRight - grid.noteX
        val merchant = expense.merchant.oneLine().takeIf { it.isNotBlank() }?.let { pager.fit(it, noteWidth, TextStyle.Bold) to TextStyle.Bold }
        val tags = expense.tags.takeIf { it.isNotEmpty() }?.let { pager.fit(it.joinToString(", "), noteWidth, TextStyle.Italic) to TextStyle.Italic }
        val commentLines = if (onPhotoPage) 1 else MAX_NOTE_LINES - listOfNotNull(merchant, tags).size
        val comment = if (onPhotoPage) expense.comment.oneLine() else expense.comment
        val note = listOfNotNull(merchant) + pager.wrap(comment, noteWidth, TextStyle.Body, commentLines).map { it to TextStyle.Body } + listOfNotNull(tags)
        val height = max(note.size, 1) * LINE + 5f
        if (pager.ensure(height)) tableHeader()
        val base = pager.y + 10f
        pager.text(row.number.toString(), grid.left, base, TextStyle.Body)
        pager.text(dateAndTime(expense), grid.dateX, base, TextStyle.Body)
        note.forEachIndexed { i, (line, style) -> pager.text(line, grid.noteX, base + i * LINE, style) }
        val amount = formatMoney(expense.amountMinor, expense.currency, locale)
        pager.text(pager.fit(amount, AMOUNT_WIDTH, TextStyle.Body), grid.amountRight, base, TextStyle.Body, rightAligned = true)
        if (!expense.share.isAll) pager.text(expense.share.toString(), grid.shareRight, base, TextStyle.Body, rightAligned = true)
        if (expense.rate != null && expense.currency != currency) {
            pager.text(rateText(expense.rate, locale), grid.rateDigitsRight, base, TextStyle.Body, rightAligned = true)
            if (expense.rateTyped) pager.text("*", grid.rateRight - 5f, base, TextStyle.Body)
        }
        if (row.convertedMinor != null) {
            val converted = formatMoney(row.convertedMinor, currency, locale)
            pager.text(pager.fit(converted, CONVERTED_WIDTH, TextStyle.Body), grid.right, base, TextStyle.Body, rightAligned = true)
        } else {
            pager.text(texts.ratePending, grid.right, base, TextStyle.Italic, rightAligned = true)
        }
        pager.y += height
        pager.rule(pager.y)
    }

    val counted = report.rows.size - report.pendingCount
    val notes = buildList {
        if (report.pendingCount > 0) add(texts.pendingNote(report.pendingCount))
        if (shareColumn) add(texts.shareNote)
        if (report.rows.any { it.expense.rateTyped && it.expense.currency != currency }) add(texts.typedRateNote)
        if (report.rows.any { !it.expense.rateTyped && it.expense.rate != null && it.expense.currency != currency }) add(texts.ecbRateNote)
    }.flatMap { pager.wrap(it, grid.right - grid.left, TextStyle.Small, MAX_NOTE_LINES) }
    // The total, the category totals and the notes stay on one page, unless there are more categories than a page holds.
    val categoryHeight = if (report.byCategory.isEmpty()) 0f else (report.byCategory.size + 1) * LINE + 14f
    pager.ensure(40f + categoryHeight + notes.size * (LINE - 1f))
    pager.y += 4f
    pager.rule(pager.y, heavy = true)
    pager.text(texts.total(counted), grid.left, pager.y + 14f, TextStyle.Bold)
    pager.text(formatMoney(report.totalMinor, currency, locale), grid.right, pager.y + 14f, TextStyle.Bold, rightAligned = true)
    pager.y += LINE + 14f
    if (report.byCategory.isNotEmpty()) {
        pager.ensure(2 * LINE + 6f)
        pager.y += 6f
        pager.text(texts.byCategory, grid.left, pager.y + 10f, TextStyle.Bold)
        pager.y += LINE + 2f
        for (total in report.byCategory) {
            pager.ensure(LINE)
            pager.text(pager.fit(total.category ?: texts.noCategory, grid.right - grid.left - 90f, TextStyle.Body), grid.left, pager.y + 9f, TextStyle.Body)
            pager.text(formatMoney(total.totalMinor, currency, locale), grid.right, pager.y + 9f, TextStyle.Body, rightAligned = true)
            pager.y += LINE
        }
        pager.y += 6f
    }

    for (line in notes) {
        pager.ensure(LINE - 1f)
        pager.text(line, grid.left, pager.y + 8f, TextStyle.Small)
        pager.y += LINE - 1f
    }

    if (photoSize != null) {
        // The photos are measured one expense at a time, so that its pages can be kept together.
        val groups = report.rows.filter { it.expense.pagesWithPhoto.isNotEmpty() }.map { row ->
            val comment = row.expense.comment.oneLine()
            fun wrapped(width: Float) = pager.wrap(comment, width, TextStyle.Small, MAX_PHOTO_COMMENT_LINES)
            row.expense.pagesWithPhoto.mapIndexed { index, page ->
                // The comment goes under the first page only.
                val half = if (index == 0) wrapped(grid.cellWidth) else emptyList()
                val full = if (index == 0) wrapped(grid.fullWidth) else emptyList()
                Photo(row, index, page, photoSize(page.path), half, full, grid)
            }
        }
        for (page in photoPages(groups)) {
            pager.newPage()
            page.forEachIndexed { i, photo ->
                photoCell(grid, pager, photo, grid.left + i * (grid.cellWidth + GUTTER), if (photo.fullPage) grid.fullWidth else grid.cellWidth, locale, texts)
            }
        }
    }

    val footer = pager.fit("${report.accountName} · ${report.period.label(locale)}", grid.right - grid.left - 80f, TextStyle.Small)
    return pager.pages.mapIndexed { index, draws ->
        ReportPage(
            draws + DrawText(footer, grid.left, grid.footer, TextStyle.Small) +
                DrawText(texts.pageOf(index + 1, pager.pages.size), grid.right, grid.footer, TextStyle.Small, rightAligned = true),
        )
    }
}

/**
 * Page number [index] (from 0) of a receipt, with its [size] if it can be read, and whether it gets a page of its own,
 * judged by its own text. [halfComment] and [fullComment] are the lines of its comment as they wrap in half of a page
 * and on a whole one; only the first page has any.
 */
private class Photo(
    val row: ReportRow,
    val index: Int,
    val page: PhotoPage,
    read: PhotoSize?,
    halfComment: List<String>,
    fullComment: List<String>,
    grid: Grid,
) {
    val size = read?.takeIf { it.width > 0 && it.height > 0 }
    val fullPage = size != null && needsFullPage(
        page.ocrText,
        grid.pointsPerPixel(size, grid.cellWidth, grid.commentHeight(halfComment.size)),
        grid.pointsPerPixel(size, grid.fullWidth, grid.commentHeight(fullComment.size)),
    )

    /** The comment lines for where the photo ends up. */
    val comment = if (fullPage) fullComment else halfComment
}

/**
 * The photos in order, two to a page, but alone on a page if either is a full page. The pages of one expense stay on
 * as few sheets as they can: if they take fewer sheets starting on a new one than after the photo that is waiting for
 * a partner, they start on a new one.
 */
private fun photoPages(groups: List<List<Photo>>): List<List<Photo>> {
    val pages = mutableListOf<MutableList<Photo>>()
    for (group in groups) {
        val fresh = mutableListOf<MutableList<Photo>>().also { group.forEach(it::add) }
        val joined = listOfNotNull(pages.lastOrNull()?.toMutableList()).toMutableList().also { group.forEach(it::add) }
        if (fresh.size < joined.size) {
            pages += fresh
        } else {
            if (pages.isNotEmpty()) pages.removeAt(pages.lastIndex) // not removeLast(): Android 13 and 14 lack the JDK 21 method that Kotlin picks
            pages += joined
        }
    }
    return pages
}

/** Puts [photo] on the last of the pages if it fits there next to what is on it, else on a new one. */
private fun MutableList<MutableList<Photo>>.add(photo: Photo) {
    val open = lastOrNull()
    if (open == null || open.size == 2 || open[0].fullPage || photo.fullPage) add(mutableListOf(photo)) else open += photo
}

private fun photoCell(grid: Grid, pager: Pager, photo: Photo, left: Float, cellWidth: Float, locale: Locale, texts: ReportTexts) {
    val expense = photo.row.expense
    // A receipt of several pages names the page; one of a single page keeps the caption it always had.
    val pages = expense.pagesWithPhoto.size
    val number = if (pages == 1) "#${photo.row.number}" else texts.receiptPage(photo.row.number, photo.index + 1, pages)
    val caption = "$number · ${expense.date} · ${formatMoney(expense.amountMinor, expense.currency, locale)}" +
        (if (expense.share.isAll) "" else " · ${texts.shareCaption(expense.share.toString())}")
    pager.text(pager.fit(caption, cellWidth, TextStyle.Small), left, grid.top + 8f, TextStyle.Small)
    val size = photo.size
    val bottom: Float
    if (size == null) {
        pager.text(texts.photoUnavailable, left, grid.photoTop + 10f, TextStyle.Italic)
        bottom = grid.photoTop + 12f
    } else {
        val width = grid.fitWidth(cellWidth, size.aspect, grid.commentHeight(photo.comment.size))
        val height = width / size.aspect
        pager.draw(DrawPhoto(photo.page.path, left, grid.photoTop, width, height, photo.fullPage))
        bottom = grid.photoTop + height
    }
    photo.comment.forEachIndexed { i, line -> pager.text(line, left, bottom + COMMENT_GAP + 8f + i * COMMENT_LINE, TextStyle.Small) }
}

/** The text with its line breaks turned into spaces, so that it fills the lines it is given. */
private fun String.oneLine() = lines().joinToString(" ")

private fun dateAndTime(expense: ReportExpense) = expense.date.toString() + expense.time?.let { " ${TIME.format(it)}" }.orEmpty()

/** The rate as printed: plain digits, at most 8 decimals, no trailing zeros, the locale's decimal separator. */
private fun rateText(rate: BigDecimal, locale: Locale): String =
    (if (rate.scale() > 8) rate.setScale(8, RoundingMode.HALF_UP) else rate).stripTrailingZeros().toPlainString()
        .replace('.', DecimalFormatSymbols.getInstance(locale).decimalSeparator)

/** The pages built so far; [y] is where the next thing goes on the last one. */
private class Pager(private val measurer: TextMeasurer, private val grid: Grid) {
    val pages = mutableListOf(mutableListOf<Draw>())
    var y = grid.top

    fun newPage() {
        pages += mutableListOf<Draw>()
        y = grid.top
    }

    /** Starts a new page unless [height] fits below [y]; returns whether it did. */
    fun ensure(height: Float): Boolean {
        if (y + height <= grid.bottom) return false
        newPage()
        return true
    }

    fun draw(draw: Draw) {
        pages.last() += draw
    }

    fun text(text: String, x: Float, baseline: Float, style: TextStyle, rightAligned: Boolean = false) =
        draw(DrawText(text, x, baseline, style, rightAligned))

    fun rule(y: Float, heavy: Boolean = false) = draw(DrawRule(y, grid.left, grid.right, heavy))

    private fun width(text: String, style: TextStyle) = measurer.width(text, style)

    /** [text], cut short with an ellipsis if it is wider than [width]. */
    fun fit(text: String, width: Float, style: TextStyle): String {
        if (width(text, style) <= width) return text
        var end = text.length
        while (end > 0 && width(text.prefix(end) + "…", style) > width) end--
        return text.prefix(end) + "…"
    }

    /** [text] broken into lines of at most [width] at spaces and line breaks; words wider than a line are split. */
    fun wrap(text: String, width: Float, style: TextStyle, maxLines: Int): List<String> {
        val lines = mutableListOf<String>()
        for (paragraph in text.lines()) {
            var line = ""
            for (word in paragraph.split(WHITESPACE).filter { it.isNotEmpty() }) {
                val joined = if (line.isEmpty()) word else "$line $word"
                if (width(joined, style) <= width) {
                    line = joined
                    continue
                }
                if (line.isNotEmpty()) lines += line
                var rest = word
                while (width(rest, style) > width) {
                    var n = rest.length - 1
                    while (n > 1 && width(rest.prefix(n), style) > width) n--
                    val head = rest.prefix(n).ifEmpty { rest.take(2) }
                    lines += head
                    rest = rest.drop(head.length)
                }
                line = rest
            }
            if (line.isNotEmpty()) lines += line
        }
        if (lines.size <= maxLines) return lines
        return lines.take(maxLines - 1) + fit(lines[maxLines - 1] + "…", width, style)
    }

    /** The first [n] chars, without half of a surrogate pair at the end. */
    private fun String.prefix(n: Int) = take(n).dropLastWhile { it.isHighSurrogate() }

    private companion object {
        val WHITESPACE = Regex("\\s+")
    }
}
