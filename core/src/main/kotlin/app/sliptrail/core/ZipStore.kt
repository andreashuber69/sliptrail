package app.sliptrail.core

import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Stores [file] in the ZIP as [name], without compression and without the deflater: a photo is a JPEG, which does not shrink any
 * more. A stored entry needs its size and checksum before its bytes, so the file is read twice; nothing is written if it cannot be
 * read the first time. Switching the deflater to NO_COMPRESSION for the photos instead corrupted entries on Android 13.
 */
fun ZipOutputStream.putStored(name: String, file: File) {
    val crc = CRC32()
    var size = 0L
    val buffer = ByteArray(64 * 1024)
    file.inputStream().use { input ->
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            crc.update(buffer, 0, read)
            size += read
        }
    }
    putNextEntry(
        ZipEntry(name).apply {
            method = ZipEntry.STORED
            this.size = size
            compressedSize = size
            this.crc = crc.value
        },
    )
    file.inputStream().use { it.copyTo(this) }
    closeEntry()
}
