package ledger.receipt.core.outline

import kotlin.math.hypot

/**
 * Steadies the outline over camera frames: a found outline moves the shown one part of the way, a
 * sudden jump replaces it, and a missing one is bridged for a few frames before it disappears.
 */
class OutlineTracker(private val follow: Double = 0.5, private val patience: Int = 4, private val jump: Double = 0.15) {
    private var shown: Quad? = null
    private var missed = 0

    /** Takes the outline found in the latest frame (null if none) and returns the one to show. */
    fun update(found: Quad?): Quad? {
        if (found == null) {
            if (++missed > patience) shown = null
            return shown
        }
        missed = 0
        val last = shown
        shown = if (last == null || last.corners.zip(found.corners).any { (a, b) -> hypot(a.x - b.x, a.y - b.y) > jump }) {
            found
        } else {
            val blended = last.corners.zip(found.corners) { a, b -> Point(a.x + (b.x - a.x) * follow, a.y + (b.y - a.y) * follow) }
            Quad(blended[0], blended[1], blended[2], blended[3])
        }
        return shown
    }
}
