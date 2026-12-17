package app.sliptrail.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import app.sliptrail.scan.PageSource
import app.sliptrail.scan.ReceiptScanner

private const val NEEDS_PERMISSION = "The camera app needs the camera permission too. You can allow it in Android's settings for SlipTrail."

/** The ways to get a receipt image. */
class Capture(val takePhoto: () -> Unit, val pickPhotos: () -> Unit)

/**
 * The system camera and the photo picker: the camera app takes the photo, once SlipTrail has the camera permission,
 * which Android requires of an app that declares it, and the picker, which needs no permission, hands over only the images that the user chooses, up to [maxImages] of them. Both pass what they got to
 * [onImages] as Uris, with the source they came from, the only thing that the rest of the scan flow knows about capture, so that an in-app camera
 * can also be one more caller of it. The camera app gives one image, and the picker at most [maxImages].
 */
@Composable
fun rememberCapture(scanner: ReceiptScanner, maxImages: Int, onImages: (PageSource, List<Uri>) -> Unit, onFailed: (String) -> Unit): Capture {
    val context = LocalContext.current
    // The camera app may need the memory and end this process, so the photo's Uri survives that.
    var photo by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val uri = photo?.let(Uri::parse)
        photo = null
        if (taken && uri != null) onImages(PageSource.CAMERA_APP, listOf(uri))
    }
    fun launchCamera() {
        val uri = scanner.newCapture()
        photo = uri.toString()
        try {
            camera.launch(uri)
        } catch (e: ActivityNotFoundException) {
            photo = null
            onFailed("No camera app found")
        } catch (e: SecurityException) {
            photo = null
            onFailed(NEEDS_PERMISSION)
        }
    }
    // Android refuses the camera app to an app that declares the CAMERA permission and does not hold it.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera() else onFailed(NEEDS_PERMISSION)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onImages(PageSource.PICKER, listOf(uri))
    }
    // A picker for several images takes two at least.
    val severalPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxImages.coerceIn(2, MediaStore.getPickImagesMaxLimit())),
    ) { uris -> if (uris.isNotEmpty()) onImages(PageSource.PICKER, uris.take(maxImages)) }
    return Capture(
        takePhoto = {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                launchCamera()
            } else {
                permission.launch(Manifest.permission.CAMERA)
            }
        },
        pickPhotos = {
            val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            if (maxImages > 1) severalPicker.launch(request) else picker.launch(request)
        },
    )
}
