package ledger.receipt.scan

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import ledger.receipt.core.outline.Luma
import ledger.receipt.core.outline.Quad
import ledger.receipt.core.outline.findReceipt

/** The longer side of the picture that the receipt is looked for in. */
private const val SEARCH_EDGE = 320

/** A cut-out that is smaller than this in either direction is not a receipt. */
private const val MIN_EDGE = 200

/** How far, as a fraction of the picture, a corner may be from where the camera showed it. */
private const val AGREEMENT = 0.12

/**
 * The receipt in [photo], cut out and straightened as if it had been photographed from straight above,
 * or null if there is no receipt to find or the one found is not where [shown], the outline that the
 * camera showed, was: then the whole photo is the safer result. The result has at most
 * [ReceiptScanner.MAX_EDGE] pixels on its longer side.
 */
internal fun flattenReceipt(photo: Bitmap, shown: Quad): Bitmap? {
    val quad = findReceipt(searchPicture(photo))?.takeIf { it.isNear(shown, AGREEMENT) } ?: return null
    val (width, height) = quad.flatSize(photo.width, photo.height)
    val scale = minOf(1.0, ReceiptScanner.MAX_EDGE.toDouble() / maxOf(width, height))
    val w = (width * scale).toInt()
    val h = (height * scale).toInt()
    if (w < MIN_EDGE || h < MIN_EDGE) return null

    val from = quad.corners.flatMap { listOf((it.x * photo.width).toFloat(), (it.y * photo.height).toFloat()) }.toFloatArray()
    val to = floatArrayOf(0f, 0f, w.toFloat(), 0f, w.toFloat(), h.toFloat(), 0f, h.toFloat())
    val matrix = Matrix()
    if (!matrix.setPolyToPoly(from, 0, to, 0, 4)) return null
    val flat = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    Canvas(flat).drawBitmap(photo, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
    return flat
}

/** [photo] as a small grayscale picture. It is halved until it is small, which averages the pixels and so keeps print from looking like edges. */
private fun searchPicture(photo: Bitmap): Luma {
    var small = photo
    while (maxOf(small.width, small.height) > 2 * SEARCH_EDGE) {
        val half = Bitmap.createScaledBitmap(small, small.width / 2, small.height / 2, true)
        if (small !== photo) small.recycle()
        small = half
    }
    val pixels = IntArray(small.width * small.height)
    small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
    val luma = Luma.ofArgb(pixels, small.width, small.height, SEARCH_EDGE)
    if (small !== photo) small.recycle()
    return luma
}
