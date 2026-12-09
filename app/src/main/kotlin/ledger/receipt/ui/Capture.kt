package ledger.receipt.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import ledger.receipt.scan.ReceiptScanner

/** The ways to get a receipt image. */
class Capture(val takePhoto: () -> Unit, val pickPhoto: () -> Unit)

/**
 * The system camera and the photo picker, which need no permission: the camera app takes the photo
 * and the picker hands over only the image that the user chooses. Both pass the image to [onImage] as a
 * Uri, the only thing that the rest of the scan flow knows about capture, so that an in-app camera
 * can later be one more caller of it.
 */
@Composable
fun rememberCapture(scanner: ReceiptScanner, onImage: (Uri) -> Unit, onFailed: (String) -> Unit): Capture {
    // The camera app may need the memory and end this process, so the photo's Uri survives that.
    var photo by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val uri = photo?.let(Uri::parse)
        photo = null
        if (taken && uri != null) onImage(uri)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onImage(uri)
    }
    return Capture(
        takePhoto = {
            val uri = scanner.newCapture()
            photo = uri.toString()
            try {
                camera.launch(uri)
            } catch (e: ActivityNotFoundException) {
                photo = null
                onFailed("No camera app found")
            }
        },
        pickPhoto = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
    )
}
