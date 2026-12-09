package ledger.receipt.ocr

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Binds the OCR helper app's service for the duration of [block], which makes blocking calls and
 * so must not run on the main thread. The helper's process may stay alive between calls.
 */
suspend fun <T> withOcrService(context: Context, block: (IOcrService) -> T): T {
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
