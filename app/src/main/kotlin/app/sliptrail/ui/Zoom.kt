package app.sliptrail.ui

import kotlin.math.max
import kotlin.math.min

internal const val MAX_ZOOM = 5f
internal const val DOUBLE_TAP_ZOOM = 2.5f

/** The longest edge, in pixels, a photo is shown at: more would not fit in a texture on every phone. */
internal const val MAX_PHOTO_EDGE = 4096

/** A photo zoomed to [scale] (1 is fit) and moved [x], [y] pixels away from the center of its area. */
internal data class Zoom(val scale: Float = 1f, val x: Float = 0f, val y: Float = 0f)

/**
 * The [width] x [height] pixels a photo is shown in, fitted to [fitWidth] x [fitHeight] at scale 1. Points are
 * measured from the center of the area.
 */
internal class ZoomArea(val width: Float, val height: Float, val fitWidth: Float, val fitHeight: Float) {
    /** [zoom], moved back so that the photo covers the area wherever it is larger than it, and stays centered where it is not. */
    fun clamp(zoom: Zoom): Zoom {
        val scale = zoom.scale.coerceIn(1f, MAX_ZOOM)
        val rangeX = max(0f, (fitWidth * scale - width) / 2)
        val rangeY = max(0f, (fitHeight * scale - height) / 2)
        return Zoom(scale, zoom.x.coerceIn(-rangeX, rangeX), zoom.y.coerceIn(-rangeY, rangeY))
    }

    /** What a pinch by [factor] around ([cx], [cy]) and a drag by ([panX], [panY]) does to [zoom]: the point under the fingers stays there. [zoom] is unchanged if ([cx], [cy]) is not a number, as the centroid of no fingers is. */
    fun transform(zoom: Zoom, cx: Float, cy: Float, panX: Float, panY: Float, factor: Float): Zoom {
        if (!cx.isFinite() || !cy.isFinite()) return zoom
        val scale = (zoom.scale * factor).coerceIn(1f, MAX_ZOOM)
        val change = scale / zoom.scale
        return clamp(Zoom(scale, (zoom.x - cx) * change + cx + panX, (zoom.y - cy) * change + cy + panY))
    }

    /** Back to fit if [zoom] is zoomed at all, else [DOUBLE_TAP_ZOOM] around the tap at ([x], [y]). */
    fun doubleTap(zoom: Zoom, x: Float, y: Float): Zoom =
        if (zoom.scale > 1f) Zoom() else transform(zoom, x, y, 0f, 0f, DOUBLE_TAP_ZOOM)

    companion object {
        /** The area for a photo of [photoWidth] x [photoHeight] pixels shown with its whole width or height filling [width] x [height]. */
        fun of(width: Float, height: Float, photoWidth: Float, photoHeight: Float): ZoomArea {
            val fit = min(width / photoWidth, height / photoHeight)
            return ZoomArea(width, height, photoWidth * fit, photoHeight * fit)
        }
    }
}

/** The power of two to divide a [width] x [height] photo by, so that its longer edge, rounded up, is at most [maxEdge] pixels. */
internal fun sampleSize(width: Int, height: Int, maxEdge: Int = MAX_PHOTO_EDGE): Int {
    var sample = 1
    while ((max(width, height) + sample - 1) / sample > maxEdge) sample *= 2
    return sample
}
