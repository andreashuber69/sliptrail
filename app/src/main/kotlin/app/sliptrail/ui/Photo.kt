package app.sliptrail.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.sliptrail.R
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val PREVIEW_EDGE = 1600
private const val THUMBNAIL_EDGE = 400

/** A receipt photo as wide as the screen, which [onClick] enlarges. Nothing shows while it loads, or if the file is gone. */
@Composable
fun Photo(file: File, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val preview by produceState<ImageBitmap?>(null, file) { value = withContext(Dispatchers.IO) { decodePreview(file, PREVIEW_EDGE) } }
    preview?.let {
        Image(
            it,
            stringResource(R.string.photo_description),
            modifier.fillMaxWidth().heightIn(max = 360.dp).clickable(onClickLabel = stringResource(R.string.photo_enlarge), onClick = onClick),
            contentScale = ContentScale.Fit,
        )
    }
}

/** A small receipt photo, one of several pages, which [onClick] enlarges. Nothing shows while it loads, or if the file is gone. */
@Composable
fun Thumbnail(file: File, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val preview by produceState<ImageBitmap?>(null, file) { value = withContext(Dispatchers.IO) { decodePreview(file, THUMBNAIL_EDGE) } }
    preview?.let {
        Image(it, description, modifier.clickable(onClickLabel = stringResource(R.string.photo_enlarge), onClick = onClick), contentScale = ContentScale.Fit)
    }
}

/** The image at about [edge] pixels on its longer edge, which is plenty for the screen and light on memory. */
private fun decodePreview(file: File, edge: Int): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    val options = BitmapFactory.Options().apply { inSampleSize = maxOf(1, maxOf(bounds.outWidth, bounds.outHeight) / edge) }
    return BitmapFactory.decodeFile(file.path, options)?.asImageBitmap()
}
