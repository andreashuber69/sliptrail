package ledger.receipt.selftest

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Test

class TombstoneTest {
    @Test
    fun summarizesSignalAbortCauseBacktraceAndRecentWarnings() {
        val frame = message { varint(1, 0x1234); string(4, "abort"); string(6, "/apex/com.android.runtime/lib64/bionic/libc.so") }
        val unnamedFrame = message { varint(1, 0xbeef); string(6, "/data/app/x/lib/arm64/libmlkit_google_ocr_pipeline.so") }
        val crashing = message { varint(1, 42); string(2, "MLHandler"); bytes(4, frame); bytes(4, unnamedFrame) }
        val other = message { varint(1, 1); string(2, "main") }
        val tombstone = message {
            varint(6, 42)
            fixed64(20) // skipped
            bytes(10, message { varint(1, 11); string(2, "SIGSEGV"); varint(3, -1); string(4, "SEGV_MAPERR") })
            string(14, "Check failed: ok")
            bytes(15, message { string(1, "null pointer dereference") })
            bytes(16, message { varint(1, 1); bytes(2, other) })
            bytes(16, message { varint(1, 42); bytes(2, crashing) })
            bytes(18, message { string(1, "main"); bytes(2, log("12:00:02", 6, "late")); bytes(2, log("12:00:00", 3, "debug")) })
            bytes(18, message { string(1, "system"); bytes(2, log("12:00:01", 5, "early")) })
        }

        assertEquals(
            """
            signal SIGSEGV (SEGV_MAPERR)
            abort: Check failed: ok
            cause: null pointer dereference
            backtrace of MLHandler:
              abort (libc.so)
              pc beef (libmlkit_google_ocr_pipeline.so)
            log:
              tag: early
              tag: late
            """.trimIndent(),
            summarizeTombstone(tombstone),
        )
    }

    private fun log(timestamp: String, priority: Long, text: String) =
        message { string(1, timestamp); varint(4, priority); string(5, "tag"); string(6, "$text\n") }

    private fun message(build: Encoder.() -> Unit) = Encoder().apply(build).toByteArray()

    /** Writes the protobuf wire format, with negative varints as 10 bytes like protoc does. */
    private class Encoder : ByteArrayOutputStream() {
        fun varint(number: Int, value: Long) {
            key(number, 0)
            raw(value)
        }

        fun fixed64(number: Int) {
            key(number, 1)
            write(ByteArray(8))
        }

        fun string(number: Int, value: String) = bytes(number, value.encodeToByteArray())

        fun bytes(number: Int, value: ByteArray) {
            key(number, 2)
            raw(value.size.toLong())
            write(value)
        }

        private fun key(number: Int, wireType: Int) = raw((number shl 3 or wireType).toLong())

        private fun raw(value: Long) {
            var rest = value
            while (rest and 0x7fL.inv() != 0L) {
                write((rest and 0x7f or 0x80).toInt())
                rest = rest ushr 7
            }
            write(rest.toInt())
        }
    }
}
