package ledger.receipt.ocr

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager.NameNotFoundException
import android.content.pm.PackageManager.PackageInfoFlags
import android.net.Uri

/** Whether the OCR helper app is installed. The manifest's `queries` entry makes it visible. */
fun isOcrHelperInstalled(context: Context): Boolean = try {
    context.packageManager.getPackageInfo(IOcrService.PACKAGE, PackageInfoFlags.of(0))
    true
} catch (e: NameNotFoundException) {
    false
}

/** Opens Android's prompt that asks whether to uninstall the OCR helper app. Needs `REQUEST_DELETE_PACKAGES`. */
fun ocrHelperUninstallIntent(): Intent = Intent(Intent.ACTION_DELETE, Uri.fromParts("package", IOcrService.PACKAGE, null))
