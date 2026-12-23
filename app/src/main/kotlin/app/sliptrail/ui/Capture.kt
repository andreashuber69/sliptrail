package app.sliptrail.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.res.Resources
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.sliptrail.R
import app.sliptrail.scan.PageSource
import app.sliptrail.scan.ReceiptScanner
import app.sliptrail.text.UiText
import app.sliptrail.text.uiText

/** The ways to get a receipt image. */
class Capture(val takePhoto: () -> Unit, val pickPhotos: () -> Unit, val pickPdf: () -> Unit, val withCamera: (() -> Unit) -> Unit)

/** Shows [message] in a snackbar, with a Settings button that calls [openSettings] if there is one. */
suspend fun SnackbarHostState.showFailure(message: UiText, resources: Resources, openSettings: (() -> Unit)?) {
    val result = showSnackbar(message.resolve(resources), openSettings?.let { resources.getString(R.string.capture_settings) }, duration = SnackbarDuration.Long)
    if (result == SnackbarResult.ActionPerformed) openSettings?.invoke()
}

/**
 * The system camera and the photo picker. The camera app takes the photo once SlipTrail holds the camera permission,
 * which Android requires of an app that declares it; the picker needs no permission and hands over only the images
 * that the user chooses, up to [maxImages] of them. Both pass what they got to [onImages] as Uris, with the source they
 * came from, the only thing that the rest of the scan flow knows about capture, so that an in-app camera can also be one
 * more caller of it. The camera app gives one image, and the picker at most [maxImages]. The system's file picker gives a PDF
 * (no permission either) to [onPdf]. [onFailed] gets what went
 * wrong, and a way to open SlipTrail's page in Android's settings when allowing the permission there is the only way on.
 */
@Composable
fun rememberCapture(
    scanner: ReceiptScanner,
    maxImages: Int,
    onImages: (PageSource, List<Uri>) -> Unit,
    onFailed: (UiText, (() -> Unit)?) -> Unit,
    onPdf: (Uri) -> Unit = {},
): Capture {
    val context = LocalContext.current
    val activity = LocalActivity.current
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
            onFailed(uiText(R.string.capture_no_camera_app), null)
        } catch (e: SecurityException) {
            photo = null
            onFailed(uiText(R.string.capture_needs_permission), null)
        }
    }
    // Android refuses the camera app to an app that declares the CAMERA permission and does not hold it.
    // The action waits here while Android's prompt shows; it is lost if this process ends meanwhile.
    val pending = remember { arrayOfNulls<() -> Unit>(1) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val action = pending[0]
        pending[0] = null
        if (granted) {
            action?.invoke()
        } else if (cameraRefusedForGood(activity)) {
            onFailed(uiText(R.string.capture_refused_for_good)) { openAppSettings(context) }
        } else {
            onFailed(uiText(R.string.capture_needs_permission), null)
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onImages(PageSource.PICKER, listOf(uri))
    }
    // A picker for several images takes two at least.
    val severalPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxImages.coerceIn(2, MediaStore.getPickImagesMaxLimit())),
    ) { uris -> if (uris.isNotEmpty()) onImages(PageSource.PICKER, uris.take(maxImages)) }
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) onPdf(uri) }
    val withCamera: (() -> Unit) -> Unit = { action ->
        if (hasCameraPermission(context)) {
            action()
        } else {
            pending[0] = action
            permission.launch(Manifest.permission.CAMERA)
        }
    }
    return Capture(
        takePhoto = { withCamera(::launchCamera) },
        pickPhotos = {
            val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            if (maxImages > 1) severalPicker.launch(request) else picker.launch(request)
        },
        pickPdf = { pdfPicker.launch(arrayOf("application/pdf")) },
        withCamera = withCamera,
    )
}
