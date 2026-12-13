package app.sliptrail.data

import java.time.Instant

/**
 * How a scanned expense was read, so that a misread can be reproduced later: when, by which build of the app (the
 * OCR helper always has the same version code, see `checkHelper`), and which of the camera's photos was kept.
 */
data class ScanRecord(
    /** When the photos were read, to the second. */
    val time: Instant,
    val versionName: String,
    val versionCode: Long,
    /** How many photos of the receipt the scan read: the in-app camera's photos per scan, or 1. */
    val shots: Int,
    /** The photo that was kept, counted from 1 in the order they were taken. */
    val kept: Int,
)
