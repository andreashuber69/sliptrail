package app.sliptrail.ocr

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager.NameNotFoundException
import android.content.pm.PackageManager.PackageInfoFlags
import android.net.Uri
import app.sliptrail.fullVersion

/** The OCR helper app's full version, or null if it is not installed. The manifest's `queries` entry makes it visible. */
fun ocrHelperVersion(context: Context): String? = try {
    context.packageManager.getPackageInfo(IOcrService.PACKAGE, PackageInfoFlags.of(0)).let { fullVersion(it.versionName, it.longVersionCode) }
} catch (e: NameNotFoundException) {
    null
}

/** Opens Android's prompt that asks whether to uninstall the OCR helper app. Needs `REQUEST_DELETE_PACKAGES`. */
fun ocrHelperUninstallIntent(): Intent = Intent(Intent.ACTION_DELETE, Uri.fromParts("package", IOcrService.PACKAGE, null))
