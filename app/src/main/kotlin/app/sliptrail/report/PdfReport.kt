package app.sliptrail.report

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import app.sliptrail.core.report.DrawPhoto
import app.sliptrail.core.report.DrawRule
import app.sliptrail.core.report.DrawText
import app.sliptrail.core.report.EnglishReportTexts
import app.sliptrail.core.report.ExpenseReport
import app.sliptrail.core.report.Margins
import app.sliptrail.core.report.PaperSize
import app.sliptrail.core.report.PhotoSize
import app.sliptrail.core.report.ReportTexts
import app.sliptrail.core.report.TextMeasurer
import app.sliptrail.core.report.TextStyle
import app.sliptrail.core.report.layoutReport
import java.io.File
import java.io.OutputStream
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Photos are drawn at this many pixels per inch of page. The PDF holds the pixels without loss, so this keeps the
 * file small while a receipt, about as wide as on paper, still reads well.
 */
private const val PHOTO_DPI = 96f

/** A photo with a page to itself is one with small text, and gets more pixels so that the text stays sharp. */
private const val FULL_PAGE_PHOTO_DPI = 150f
private const val POINTS_PER_INCH = 72f

/**
 * Draws a laid-out [ExpenseReport] with Android's own PDF renderer. [filesDir] is what the photo paths are relative
 * to. Meant for a background thread: it reads and decodes every photo.
 */
class PdfReport(private val filesDir: File, private val locale: Locale, private val texts: ReportTexts = EnglishReportTexts) {
    // The page is 1 point per pixel, so without the two flags Android rounds each glyph advance to whole pixels, which
    // at 8 to 9 pt spaces letters unevenly.
    private val text = TextStyle.entries.associateWith { style ->
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            textSize = style.size
            typeface = Typeface.create(
                Typeface.SANS_SERIF,
                when {
                    style.bold && style.italic -> Typeface.BOLD_ITALIC
                    style.bold -> Typeface.BOLD
                    style.italic -> Typeface.ITALIC
                    else -> Typeface.NORMAL
                },
            )
        }
    }
    private val light = Paint().apply { strokeWidth = 0.4f; color = 0xFF999999.toInt() }
    private val heavy = Paint().apply { strokeWidth = 0.8f; color = 0xFF333333.toInt() }
    private val photoPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    /** Writes [report] to [out] on pages of [paper] inside [margins], with its receipt photos if [withPhotos]; returns the number of pages. */
    fun write(report: ExpenseReport, paper: PaperSize, margins: Margins, withPhotos: Boolean, created: LocalDate, out: OutputStream): Int {
        val measurer = TextMeasurer { string, style -> text.getValue(style).measureText(string) }
        val pages = layoutReport(report, locale, paper, margins, created, measurer, if (withPhotos) ::photoSize else null, texts)
        val document = PdfDocument()
        try {
            for ((index, page) in pages.withIndex()) {
                val pdfPage = document.startPage(PdfDocument.PageInfo.Builder(paper.width.toInt(), paper.height.toInt(), index + 1).create())
                for (draw in page.draws) {
                    when (draw) {
                        is DrawText -> {
                            val paint = text.getValue(draw.style)
                            val x = if (draw.rightAligned) draw.x - paint.measureText(draw.text) else draw.x
                            pdfPage.canvas.drawText(draw.text, x, draw.baseline, paint)
                        }
                        is DrawRule -> pdfPage.canvas.drawLine(draw.left, draw.y, draw.right, draw.y, if (draw.heavy) heavy else light)
                        is DrawPhoto -> drawPhoto(pdfPage.canvas, draw)
                    }
                }
                document.finishPage(pdfPage)
            }
            document.writeTo(out)
        } finally {
            document.close()
        }
        return pages.size
    }

    /** The photo's file, if [path] stays inside [filesDir] and exists. */
    private fun photoFile(path: String): File? = filesDir.resolve(path).normalize().takeIf { it.startsWith(filesDir.normalize()) && it.isFile }

    private fun bounds(file: File) = BitmapFactory.Options().apply {
        inJustDecodeBounds = true
        BitmapFactory.decodeFile(file.path, this)
    }

    private fun photoSize(path: String): PhotoSize? {
        val bounds = photoFile(path)?.let(::bounds) ?: return null
        return if (bounds.outWidth > 0 && bounds.outHeight > 0) PhotoSize(bounds.outWidth, bounds.outHeight) else null
    }

    /**
     * Draws the photo downscaled to [PHOTO_DPI] for its box, or to [FULL_PAGE_PHOTO_DPI] if it has a page to itself.
     * The page only records the draw and reads the pixels when the document is written, so the bitmap stays alive
     * until then; 565 halves what that costs.
     */
    private fun drawPhoto(canvas: Canvas, photo: DrawPhoto) {
        val file = photoFile(photo.path) ?: return
        val dpi = if (photo.fullPage) FULL_PAGE_PHOTO_DPI else PHOTO_DPI
        val wantWidth = (photo.width * dpi / POINTS_PER_INCH).roundToInt().coerceAtLeast(1)
        val wantHeight = (photo.height * dpi / POINTS_PER_INCH).roundToInt().coerceAtLeast(1)
        val size = bounds(file)
        var sample = 1
        while (size.outWidth / (sample * 2) >= wantWidth && size.outHeight / (sample * 2) >= wantHeight) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val decoded = BitmapFactory.decodeFile(file.path, options) ?: return
        val bitmap = if (decoded.width > wantWidth) Bitmap.createScaledBitmap(decoded, wantWidth, wantHeight, true) else decoded
        if (bitmap !== decoded) decoded.recycle()
        canvas.drawBitmap(bitmap, null, RectF(photo.left, photo.top, photo.left + photo.width, photo.top + photo.height), photoPaint)
    }
}
