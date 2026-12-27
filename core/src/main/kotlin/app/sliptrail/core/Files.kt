package app.sliptrail.core

import java.io.File

/** The file at [path], relative to this folder, or null when the path leads out of it. */
fun File.fileInside(path: String): File? = resolve(path).normalize().takeIf { it.startsWith(normalize()) }
