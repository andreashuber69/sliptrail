package app.sliptrail.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.sliptrail.R
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Below this the photo is too small to be worth showing, so a phone that can't hold even that shows an error. */
private const val MIN_PHOTO_EDGE = 1024

private class Decoded(val image: ImageBitmap?)

/**
 * The receipt's photos on the whole screen, black around them, opened at the page [start]. Swipe to the other pages
 * while a photo is shown whole; pinch to zoom up to five times, drag to move a zoomed photo, double-tap
 * to switch between fit and 2.5 times. Back or "Close" calls [onClose].
 */
@Composable
fun PhotoViewer(files: List<File>, start: Int, onClose: () -> Unit) {
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val pager = rememberPagerState(start.coerceIn(files.indices)) { files.size }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(pager, Modifier.fillMaxSize(), key = { files[it].path }) { page -> PhotoPage(files[page]) }
            if (files.size > 1) {
                Text(
                    stringResource(R.string.field_page_of, pager.currentPage + 1, files.size),
                    Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.systemBars).padding(16.dp),
                    color = Color.White,
                )
            }
            TextButton(
                onClick = onClose,
                modifier = Modifier.align(Alignment.TopStart).windowInsetsPadding(WindowInsets.systemBars),
                colors = ButtonDefaults.textButtonColors(containerColor = Color.Black.copy(alpha = 0.6f), contentColor = Color.White),
            ) { Text(stringResource(R.string.action_close)) }
        }
    }
}

@Composable
private fun PhotoPage(file: File) {
    val decoded by produceState<Decoded?>(null, file) { value = Decoded(withContext(Dispatchers.IO) { decodeFull(file) }) }
    Box(Modifier.fillMaxSize()) {
        val ready = decoded
        when {
            ready == null -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
            ready.image == null -> Text(stringResource(R.string.viewer_cannot_open), Modifier.align(Alignment.Center), color = Color.White)
            else -> ZoomableImage(ready.image)
        }
    }
}

@Composable
private fun ZoomableImage(image: ImageBitmap) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableStateOf(Zoom()) }
    val area = remember(size, image) { ZoomArea.of(size.width.toFloat(), size.height.toFloat(), image.width.toFloat(), image.height.toFloat()) }
    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { size = it }
            .pointerInput(area) {
                detectTapGestures(onDoubleTap = { tap -> zoom = area.doubleTap(zoom, tap.x - area.width / 2, tap.y - area.height / 2) })
            }
            .pointerInput(area) {
                // A drag with one finger moves the photo only when it is zoomed, so that at fit it swipes to the next page.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.any { it.isConsumed }) break
                        val pressed = event.changes.count { it.pressed }
                        // The event in which the last finger lifts has no centroid, so it changes nothing.
                        if (pressed > 0 && (zoom.scale > 1f || pressed > 1)) {
                            val centroid = event.calculateCentroid()
                            val pan = event.calculatePan()
                            zoom = area.transform(zoom, centroid.x - area.width / 2, centroid.y - area.height / 2, pan.x, pan.y, event.calculateZoom())
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        Image(
            image,
            stringResource(R.string.photo_description),
            Modifier.fillMaxSize().graphicsLayer {
                scaleX = zoom.scale
                scaleY = zoom.scale
                translationX = zoom.x
                translationY = zoom.y
            },
            contentScale = ContentScale.Fit,
            filterQuality = FilterQuality.Medium,
        )
    }
}

/**
 * The photo as it was saved, or at most [MAX_PHOTO_EDGE] pixels on its longer edge: at that size a pixel of the
 * screen at five times zoom is still about a pixel of the photo. Smaller if memory runs out; null if it can't be read.
 */
private fun decodeFull(file: File): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var edge = MAX_PHOTO_EDGE
    while (edge >= MIN_PHOTO_EDGE) {
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, edge) }
        try {
            return BitmapFactory.decodeFile(file.path, options)?.asImageBitmap()
        } catch (e: OutOfMemoryError) {
            edge /= 2
        }
    }
    return null
}
