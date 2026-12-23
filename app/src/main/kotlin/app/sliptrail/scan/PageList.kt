package app.sliptrail.scan

import app.sliptrail.R
import app.sliptrail.data.MAX_PAGES
import app.sliptrail.text.UiText
import app.sliptrail.text.uiPlural
import app.sliptrail.text.uiText
import java.io.File
import java.io.Serializable

/** Where the first photo of a scan came from, which decides what "Add photo" on the Pages screen does. */
enum class PageSource { CAMERA_APP, PICKER, IN_APP }

/**
 * Whether a scan of [images] pictures from [source] goes to the Pages screen before the review. The camera app returns after
 * every photo and has no Done of its own; the picker ends there when it gave several images; the in-app camera when its
 * Multi-page switch ([multiPage]) is on. One photo from the in-app camera or the picker goes straight to the review.
 */
fun endsOnPages(source: PageSource, images: Int, multiPage: Boolean): Boolean = when (source) {
    PageSource.CAMERA_APP -> true
    PageSource.PICKER -> images > 1
    PageSource.IN_APP -> multiPage
}

/**
 * The pages of a scan so far: the ids of their scans in [ReceiptScanner], in the order of the receipt, at most
 * [MAX_PAGES]. Immutable, so that it saves and restores as the list of ids.
 */
class PageList(ids: List<String> = emptyList()) : Serializable {
    val ids: List<String> = ArrayList(ids)

    init {
        require(this.ids.size <= MAX_PAGES) { "${this.ids.size} pages, at most $MAX_PAGES" }
        require(this.ids.toSet().size == this.ids.size) { "A page is listed twice" }
    }

    val size get() = ids.size

    /** How many more pages fit. */
    val room get() = MAX_PAGES - ids.size

    /** [added] after the pages, as many as fit; the caller discards the rest. */
    fun add(added: List<String>): PageList = PageList(ids + added.filter { it !in ids }.take(room))

    fun remove(id: String) = PageList(ids - id)

    /** Without the pages [gone]. */
    fun removeAll(gone: Collection<String>) = PageList(ids - gone.toSet())

    /** The page [id] one place earlier; the first stays. */
    fun moveUp(id: String): PageList = moved(id, -1)

    /** The page [id] one place later; the last stays. */
    fun moveDown(id: String): PageList = moved(id, 1)

    private fun moved(id: String, by: Int): PageList {
        val from = ids.indexOf(id)
        val to = from + by
        if (from < 0 || to !in ids.indices) return this
        return PageList(ids.toMutableList().apply { add(to, removeAt(from)) })
    }

    override fun equals(other: Any?) = other is PageList && other.ids == ids

    override fun hashCode() = ids.hashCode()
}

/** What the confirmation of a delete says about the photos that go with the expense of [pages] pages. */
fun photosDeletedNote(pages: Int): UiText =
    if (pages == 0) uiText(R.string.note_cannot_undo) else uiPlural(R.plurals.note_photos_deleted, pages)

/** What Back on the review or the Pages screen says is thrown away with [pages] pages. */
fun scanDiscardNote(pages: Int): UiText = uiPlural(R.plurals.note_scan_discard, pages.coerceAtLeast(1))

/** What is said when [skipped] of the images could not be read, or null if all could. */
fun skippedImagesNote(skipped: Int): String? = if (skipped > 0) "$skipped of the images could not be read" else null

/** What is said when [cut] pages of a PDF were left out because the receipt has no more room, or null if none were. */
fun cutPagesNote(cut: Int): String? = if (cut > 0) "${if (cut == 1) "1 more page" else "$cut more pages"} did not fit and ${if (cut == 1) "was" else "were"} left out" else null

/** Whether an import that made [pages] pages, with [failed] images that could not be read and [cut] that did not fit, goes straight to the review: one page and nothing to tell. */
fun goesToReview(pages: Int, failed: Int, cut: Int): Boolean = pages == 1 && failed == 0 && cut == 0

/** What is said when importing files failed: the words of an [ImportProblem], or a general one. */
fun importFailure(e: Exception): String = (e as? ImportProblem)?.message ?: "Cannot read this file"

/** The ids among [ids] whose scan [file] no longer exists, as after the cache was cleaned. */
fun gonePages(ids: List<String>, file: (String) -> File): List<String> = ids.filter { !file(it).exists() }

/** What is said when [gone] photos left the scan cache before they were used, or null if none did. */
fun gonePhotosNote(gone: Int): String? = when (gone) {
    0 -> null
    1 -> "A photo was no longer there and was left out."
    else -> "$gone photos were no longer there and were left out."
}
