package ledger.receipt.ocr

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.content.pm.PackageManager.NameNotFoundException
import android.content.pm.PackageManager.PackageInfoFlags
import android.os.IBinder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Binds the OCR helper app's service for the duration of [block], which makes blocking calls and
 * so must not run on the main thread. The helper's process may stay alive between calls.
 */
suspend fun <T> withOcrService(context: Context, block: (IOcrService) -> T): T {
    checkHelper(context)
    val service = CompletableDeferred<IOcrService>()
    val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            service.complete(IOcrService.Stub.asInterface(binder))
        }

        override fun onServiceDisconnected(name: ComponentName) = Unit

        override fun onBindingDied(name: ComponentName) {
            service.completeExceptionally(IllegalStateException("The OCR service binding died"))
        }
    }
    try {
        val intent = Intent().setClassName(IOcrService.PACKAGE, IOcrService.SERVICE)
        check(context.bindService(intent, connection, Context.BIND_AUTO_CREATE)) { "Cannot bind the OCR service" }
        val ocr = withTimeoutOrNull(10_000) { service.await() } ?: error("The OCR service did not start")
        return block(ocr)
    } finally {
        context.unbindService(connection)
    }
}

/** The OCR helper app is missing, or this app won't send it images. */
class OcrHelperUnavailable(message: String) : IllegalStateException(message)

/** Refuses a helper that isn't signed with this app's key or that may use the network. */
private fun checkHelper(context: Context) {
    val packages = context.packageManager
    val helper = try {
        packages.getPackageInfo(IOcrService.PACKAGE, PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
    } catch (e: NameNotFoundException) {
        throw OcrHelperUnavailable("The OCR helper app ${IOcrService.PACKAGE} is not installed")
    }
    val problem = helperProblem(
        signaturesMatch = packages.checkSignatures(context.packageName, helper.packageName) == PackageManager.SIGNATURE_MATCH,
        helperPermissions = helper.requestedPermissions.orEmpty().asList(),
    )
    if (problem != null) throw OcrHelperUnavailable(problem)
}

/** Why the helper can't be used, or null if it can. */
internal fun helperProblem(signaturesMatch: Boolean, helperPermissions: List<String>): String? = when {
    !signaturesMatch -> "The OCR helper app is signed with a different key than this app"
    Manifest.permission.INTERNET in helperPermissions -> "The OCR helper app has the INTERNET permission"
    else -> null
}
