package app.sliptrail.data

import app.sliptrail.core.fileInside
import java.io.File

/** Deletes the photo at [path], relative to [filesDir], unless the path leads out of it. */
internal fun deletePhoto(filesDir: File, path: String) {
    filesDir.fileInside(path)?.delete()
}
