package app.sliptrail.ui

import android.Manifest
import android.content.Context
import android.net.Uri
import android.util.Size
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import app.sliptrail.core.outline.Luma
import app.sliptrail.core.outline.OutlineTracker
import app.sliptrail.core.outline.Quad
import app.sliptrail.core.outline.findReceipt
import app.sliptrail.scan.MultiShot
import app.sliptrail.scan.Shot
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

/** The longer side of the pictures that the outline is looked for in: small, so that this keeps up with the camera. */
private const val OUTLINE_EDGE = 160

/**
 * The in-app camera: a live view with the receipt's outline drawn on it. The shutter takes [MultiShot.count] photos
 * back to back, and [onShots] gets them, each written to a Uri from [newCapture] with the
 * outline that was showing as it was taken (null if none), which says where the receipt is to be cropped.
 * The Multi-page switch, [multiPage] and [onMultiPage], says whether the photos are one page of several; there is none if [onMultiPage] is null.
 */
@Composable
fun CameraScreen(
    multiShot: MultiShot,
    newCapture: () -> Uri,
    onShots: (List<Shot>) -> Unit,
    onBack: () -> Unit,
    multiPage: Boolean = false,
    onMultiPage: ((Boolean) -> Unit)? = null,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var granted by remember { mutableStateOf(hasCameraPermission(context)) }
    var asked by rememberSaveable { mutableStateOf(false) }
    // Once Android no longer asks, the permission can only be allowed in its settings.
    var refusedForGood by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        refusedForGood = !it && cameraRefusedForGood(activity)
    }
    // Back from Android's settings, the permission may have been allowed.
    val owner = activity as LifecycleOwner
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) granted = hasCameraPermission(context) }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) {
        if (!granted && !asked) {
            asked = true
            ask.launch(Manifest.permission.CAMERA)
        }
    }
    if (granted) {
        LiveCamera(multiShot, newCapture, onShots, onBack, multiPage, onMultiPage)
    } else {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), Arrangement.Center) {
            Text(
                if (refusedForGood) "The camera needs the camera permission. Android no longer asks for it: allow it on SlipTrail's page in Android's settings."
                else "The camera needs the camera permission.",
            )
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), Arrangement.spacedBy(8.dp)) {
                BrandButton(onClick = { if (refusedForGood) openAppSettings(context) else ask.launch(Manifest.permission.CAMERA) }) {
                    Text(if (refusedForGood) "Open settings" else "Allow camera")
                }
                BackButton(onBack)
            }
        }
    }
}

@Composable
private fun LiveCamera(
    multiShot: MultiShot,
    newCapture: () -> Uri,
    onShots: (List<Shot>) -> Unit,
    onBack: () -> Unit,
    multiPage: Boolean,
    onMultiPage: ((Boolean) -> Unit)?,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalActivity.current as LifecycleOwner
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var request by remember { mutableStateOf<SurfaceRequest?>(null) }
    var outline by remember { mutableStateOf<Quad?>(null) }
    // The outline changes with every frame, but what it says only when it appears or goes.
    val outlined by remember { derivedStateOf { outline != null } }
    var aspect by remember { mutableFloatStateOf(3f / 4f) }
    // What the shutter is doing while the photos are taken, which is the whole time that this is not null.
    var status by remember { mutableStateOf<String?>(null) }
    val working = status != null
    val visible = remember { AtomicBoolean(true) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    // The photo is 4:3 and at most 4096 pixels wide, which is what the scan keeps anyway; the preview and the frames that the outline is found in are 4:3 too, so that all three show the same view.
    val photo = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).setResolutionSelector(selector(4096, 3072, ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build() }
    DisposableEffect(Unit) { onDispose { visible.set(false) } }

    LaunchedEffect(Unit) {
        try {
            val provider = ProcessCameraProvider.awaitInstance(context)
            val preview = Preview.Builder().setResolutionSelector(selector(1280, 960, ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()
            preview.setSurfaceProvider { request = it }
            val tracker = OutlineTracker()
            val frames = ImageAnalysis.Builder()
                .setResolutionSelector(selector(640, 480, ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            frames.setAnalyzer(executor) { frame ->
                try {
                    val plane = frame.planes[0]
                    val luma = Luma.ofPlane(plane.buffer, frame.width, frame.height, plane.rowStride, plane.pixelStride, OUTLINE_EDGE)
                        .rotated(frame.imageInfo.rotationDegrees)
                    aspect = luma.width.toFloat() / luma.height
                    outline = tracker.update(findReceipt(luma))
                } catch (e: Exception) {
                    // A frame that can't be read shows no outline; it must not stop the camera.
                    outline = tracker.update(null)
                } finally {
                    frame.close()
                }
            }
            provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, frames, photo)
            try {
                awaitCancellation()
            } finally {
                provider.unbindAll()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            snackbar.showSnackbar("Cannot open the camera")
        } finally {
            executor.shutdown()
        }
    }

    fun shoot() {
        val count = multiShot.count
        status = if (count == 1) "Taking the photo" else "Hold still: photo 1 of $count"
        scope.launch {
            val shots = mutableListOf<Shot>()
            try {
                for (n in 1..count) {
                    // The user left the camera: nobody wants the photos any more.
                    if (!visible.get()) return@launch
                    if (n > 1) status = "Hold still: photo $n of $count"
                    val target = newCapture()
                    val shown = outline
                    // A photo that fails ends the series, with those taken so far.
                    if (!photo.capture(context, target)) break
                    shots += Shot(target, shown)
                }
                if (shots.isEmpty()) {
                    status = null
                    snackbar.showSnackbar("Cannot take the photo")
                } else {
                    val taken = shots.toList()
                    shots.clear()
                    onShots(taken)
                }
            } finally {
                for (shot in shots) context.contentResolver.delete(shot.image, null, null)
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
        Box(Modifier.align(Alignment.Center).aspectRatio(aspect)) {
            request?.let { CameraXViewfinder(it, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
            val color = BrandAmber
            Canvas(Modifier.fillMaxSize()) {
                outline?.let { quad ->
                    val corners = quad.corners.map { Offset((it.x * size.width).toFloat(), (it.y * size.height).toFloat()) }
                    val path = Path().apply {
                        moveTo(corners[0].x, corners[0].y)
                        for (corner in corners.drop(1)) lineTo(corner.x, corner.y)
                        close()
                    }
                    drawPath(path, color.copy(alpha = 0.2f))
                    drawPath(path, color, style = Stroke(width = 3.dp.toPx(), join = StrokeJoin.Round))
                }
            }
        }
        Column(Modifier.align(Alignment.TopCenter).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                status ?: if (outlined) "The photo will be cropped to the outline" else "No outline: the whole photo is kept. A receipt on a darker surface works best.",
                color = Color.White,
            )
            if (onMultiPage != null) {
                Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Text("Multi-page", color = Color.White)
                    Switch(multiPage, onMultiPage, enabled = !working)
                }
            }
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            BackButton(onBack, tint = Color.White)
            BrandButton(onClick = ::shoot, enabled = !working && request != null) { Text("Take photo") }
        }
        if (working) CircularProgressIndicator(Modifier.align(Alignment.Center))
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 72.dp))
    }
}

/** 4:3, as close to [width] x [height] (the sensor's landscape orientation) as [fallback] allows. */
private fun selector(width: Int, height: Int, fallback: Int) = ResolutionSelector.Builder()
    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
    .setResolutionStrategy(ResolutionStrategy(Size(width, height), fallback))
    .build()

/** Takes a photo into [target]; false, with nothing left at [target], if that failed. */
private suspend fun ImageCapture.capture(context: Context, target: Uri): Boolean = suspendCancellableCoroutine { done ->
    val resolver = context.contentResolver
    val out = resolver.openOutputStream(target)
    if (out == null) {
        done.resume(false)
    } else {
        takePicture(
            ImageCapture.OutputFileOptions.Builder(out).build(),
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(results: ImageCapture.OutputFileResults) {
                    out.close()
                    // The user left the camera before the photo was saved: nobody wants it any more.
                    if (done.isActive) done.resume(true) else resolver.delete(target, null, null)
                }

                override fun onError(exception: ImageCaptureException) {
                    out.close()
                    resolver.delete(target, null, null)
                    if (done.isActive) done.resume(false)
                }
            },
        )
    }
}
