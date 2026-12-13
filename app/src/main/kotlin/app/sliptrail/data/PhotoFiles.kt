package app.sliptrail.data

import java.io.File

/** Deletes the photo at [path], relative to [filesDir], unless the path leads out of it. */
internal fun deletePhoto(filesDir: File, path: String) {
    val file = filesDir.resolve(path).normalize()
    if (file.startsWith(filesDir.normalize())) file.delete()
}
