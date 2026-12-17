package app.sliptrail.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ZoomTest {
    // A 3000 x 2000 photo in a 1000 x 2000 area: 1000 wide and about 667 high at fit, with room above and below.
    private val wide = ZoomArea.of(1000f, 2000f, 3000f, 2000f)

    // A 1000 x 4000 photo in the same area: 500 wide and 2000 high at fit, with room left and right.
    private val tall = ZoomArea.of(1000f, 2000f, 1000f, 4000f)

    private fun assertZoom(scale: Float, x: Float, y: Float, actual: Zoom) {
        assertEquals("scale", scale, actual.scale, 0.01f)
        assertEquals("x", x, actual.x, 0.01f)
        assertEquals("y", y, actual.y, 0.01f)
    }

    @Test
    fun fitsThePhotoIntoTheArea() {
        assertEquals(1000f, wide.fitWidth, 0.01f)
        assertEquals(666.67f, wide.fitHeight, 0.01f)
        assertEquals(500f, tall.fitWidth, 0.01f)
        assertEquals(2000f, tall.fitHeight, 0.01f)
    }

    @Test
    fun aFitPhotoCannotBeMoved() {
        assertZoom(1f, 0f, 0f, wide.transform(Zoom(), 0f, 0f, 300f, -300f, 1f))
        assertZoom(1f, 0f, 0f, tall.transform(Zoom(), 0f, 0f, 300f, -300f, 1f))
    }

    @Test
    fun pinchingKeepsThePointUnderTheFingersInPlace() {
        // The point at x = 400 stays at x = 400 while the photo doubles: its offset from the center of the photo doubles to 800.
        assertZoom(2f, -400f, 0f, wide.transform(Zoom(), 400f, 0f, 0f, 0f, 2f))
        // Around the center, nothing moves.
        assertZoom(2f, 0f, 0f, wide.transform(Zoom(), 0f, 0f, 0f, 0f, 2f))
    }

    @Test
    fun dragsWithThePinch() {
        assertZoom(2f, 100f, 0f, wide.transform(Zoom(), 0f, 0f, 100f, 50f, 2f))
    }

    @Test
    fun aCentroidOfNoFingersChangesNothing() {
        // The event in which the last finger lifts has no centroid: NaN, not a point.
        val zoomed = Zoom(2f, 300f, 0f)
        assertZoom(2f, 300f, 0f, wide.transform(zoomed, Float.NaN, Float.NaN, 0f, 0f, 1f))
        assertZoom(2f, 300f, 0f, wide.transform(zoomed, 0f, Float.NaN, 10f, 10f, 2f))
        assertZoom(2f, 300f, 0f, wide.transform(zoomed, Float.POSITIVE_INFINITY, 0f, 0f, 0f, 1f))
    }

    @Test
    fun zoomStaysBetweenFitAndFiveTimes() {
        assertZoom(MAX_ZOOM, 0f, 0f, wide.transform(Zoom(), 0f, 0f, 0f, 0f, 100f))
        assertZoom(1f, 0f, 0f, wide.transform(Zoom(2f), 0f, 0f, 0f, 0f, 0.1f))
    }

    @Test
    fun zoomingFurtherOnceAtTheLimitMovesNothing() {
        val limit = Zoom(MAX_ZOOM, 300f, 0f)
        assertZoom(MAX_ZOOM, 300f, 0f, wide.transform(limit, 123f, 45f, 0f, 0f, 1.5f))
    }

    @Test
    fun theEdgesOfThePhotoStopAtTheEdgesOfTheArea() {
        // Doubled, the wide photo is 2000 wide in a 1000 area: it can move 500 either way, but not up or down, as it is shorter than the area.
        assertZoom(2f, 500f, 0f, wide.transform(Zoom(2f), 0f, 0f, 900f, 900f, 1f))
        assertZoom(2f, -500f, 0f, wide.transform(Zoom(2f), 0f, 0f, -900f, -900f, 1f))
        // The tall photo is 4000 high when doubled in a 2000 area: 1000 either way, and not sideways.
        assertZoom(2f, 0f, 1000f, tall.transform(Zoom(2f), 0f, 0f, 900f, 1200f, 1f))
        assertZoom(2f, 0f, -1000f, tall.transform(Zoom(2f), 0f, 0f, -900f, -1200f, 1f))
    }

    @Test
    fun zoomingOutPullsThePhotoBackToTheCenter() {
        assertZoom(1f, 0f, 0f, wide.transform(Zoom(2f, 500f, 0f), 0f, 0f, 0f, 0f, 0.5f))
        // At 1.5 the photo is 1500 wide in a 1000 area, so it can move 250 either way: the offset halves to that.
        assertZoom(1.5f, 250f, 0f, wide.transform(Zoom(3f, 500f, 0f), 0f, 0f, 0f, 0f, 0.5f))
    }

    @Test
    fun doubleTapZoomsInAroundTheTapAndThenBackToFit() {
        val zoomed = wide.doubleTap(Zoom(), 400f, 100f)
        assertZoom(DOUBLE_TAP_ZOOM, -600f, 0f, zoomed)
        assertZoom(1f, 0f, 0f, wide.doubleTap(zoomed, 0f, 0f))
        assertZoom(1f, 0f, 0f, wide.doubleTap(Zoom(5f, 100f, 0f), 0f, 0f))
    }

    @Test
    fun doubleTapAtAnEdgeStopsAtTheEdgeOfThePhoto() {
        // 2.5 times 1000 is 2500 in a 1000 area: 750 either way, reached by a tap at the edge, 500 from the center.
        assertZoom(DOUBLE_TAP_ZOOM, -750f, 0f, wide.doubleTap(Zoom(), 500f, 0f))
        assertZoom(DOUBLE_TAP_ZOOM, 750f, 0f, wide.doubleTap(Zoom(), -500f, 0f))
    }

    @Test
    fun readsAPhotoUpToTheLimitWithoutShrinkingIt() {
        assertEquals(1, sampleSize(4000, 3000))
        assertEquals(1, sampleSize(3000, 4096))
        assertEquals(1, sampleSize(0, 0))
    }

    @Test
    fun shrinksALargerPhotoByAPowerOfTwoUntilItFits() {
        assertEquals(2, sampleSize(3000, 4097))
        assertEquals(2, sampleSize(8192, 6000))
        assertEquals(4, sampleSize(8193, 6000))
        assertEquals(4, sampleSize(12000, 9000))
    }
}
