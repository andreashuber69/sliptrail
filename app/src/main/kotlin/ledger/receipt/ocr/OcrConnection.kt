package ledger.receipt.ocr

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Binds the isolated OCR service for the duration of [block], which makes blocking calls and
 * so must not run on the main thread. The system stops the OCR process after the last unbind.
 */
suspend fun <T> withOcrService(
    context: Context,
    service: Class<out OcrService> = OcrService::class.java,
    block: (IOcrService) -> T,
): T {
    val connected = CompletableDeferred<IOcrService>()
    val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            connected.complete(IOcrService.Stub.asInterface(binder))
        }

        override fun onServiceDisconnected(name: ComponentName) = Unit

        override fun onBindingDied(name: ComponentName) {
            connected.completeExceptionally(IllegalStateException("The OCR service binding died"))
        }
    }
    try {
        check(context.bindService(Intent(context, service), connection, Context.BIND_AUTO_CREATE)) {
            "Cannot bind the OCR service"
        }
        val ocr = withTimeoutOrNull(10_000) { connected.await() } ?: error("The OCR service did not start")
        return block(ocr)
    } finally {
        context.unbindService(connection)
    }
}
