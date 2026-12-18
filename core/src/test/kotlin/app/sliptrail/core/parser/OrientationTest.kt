package app.sliptrail.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals

class OrientationTest {
    private fun lines(angle: Float, vararg texts: String) = texts.map { OcrLine(it, Box(0, 0, 10, 10), angle) }

    private val page = arrayOf("Hofweissbad", "Gesamt 419.70", "Kreditkarte", "MwSt 8.1%")

    @Test
    fun leavesUprightTextAlone() {
        assertEquals(0, uprightTurns(lines(0f, *page)))
        assertEquals(0, uprightTurns(lines(4.5f, *page)))
        assertEquals(0, uprightTurns(lines(-12f, *page)))
    }

    @Test
    fun turnsSidewaysTextBack() {
        assertEquals(3, uprightTurns(lines(90f, *page)))
        assertEquals(3, uprightTurns(lines(84f, *page)))
        assertEquals(1, uprightTurns(lines(-90f, *page)))
        assertEquals(1, uprightTurns(lines(-97f, *page)))
    }

    @Test
    fun turnsUpsideDownTextBack() {
        assertEquals(2, uprightTurns(lines(180f, *page)))
        assertEquals(2, uprightTurns(lines(-176f, *page)))
    }

    @Test
    fun followsTheMajorityByText() {
        val sideways = lines(90f, "Informationsrechnung", "Gesamt 419.70", "Kreditkarte")
        val upright = lines(0f, "Visa")
        assertEquals(3, uprightTurns(sideways + upright))
        assertEquals(0, uprightTurns(lines(90f, "Gesamt 419.70") + lines(0f, "Hofweissbad Information")))
    }

    @Test
    fun ignoresShortLinesAndLinesBetweenTheQuarterTurns() {
        assertEquals(0, uprightTurns(lines(90f, "1", "CH", "-") + lines(0f, "Gesamt 419.70")))
        assertEquals(0, uprightTurns(lines(45f, *page)))
        assertEquals(0, uprightTurns(emptyList()))
    }

    @Test
    fun keepsATurnedPhotoThatReadsAboutAsWell() {
        val before = lines(90f, *page)
        assertEquals(true, keepTurned(before, lines(0f, *page)))
        // A dense page reads alike either way, give or take a few characters of noise.
        assertEquals(true, keepTurned(before, lines(0f, "Hofweissbad", "Gesamt 419.70", "Kreditkarte", "MwSt")))
        assertEquals(true, keepTurned(before, lines(0f, *page, "Z")))
        assertEquals(true, keepTurned(emptyList(), emptyList()))
    }

    @Test
    fun dropsATurnedPhotoThatReadsClearlyWorse() {
        val before = lines(90f, *page)
        assertEquals(false, keepTurned(before, lines(0f, "Hofweissbad", "Gesamt")))
        assertEquals(false, keepTurned(before, emptyList()))
    }

    @Test
    fun theBoundaryIsNinetyPercentOfTheCharacters() {
        // The page has 39 letters and digits: 35 is under 90 %, 36 is over.
        val before = lines(90f, *page)
        assertEquals(39, readableCharacters(before))
        assertEquals(false, keepTurned(before, lines(0f, "a".repeat(35))))
        assertEquals(true, keepTurned(before, lines(0f, "a".repeat(36))))
    }

    @Test
    fun dropsATurnedPhotoWhoseLinesAreStillTurned() {
        val before = lines(90f, *page)
        // A wrong turn reads as many characters, but its lines are rotated.
        assertEquals(false, keepTurned(before, lines(90f, *page)))
        assertEquals(false, keepTurned(before, lines(180f, *page)))
        assertEquals(false, keepTurned(before, lines(-90f, *page)))
        // Lines that do not agree on a quarter turn do not ask for one: 22 of 39 characters (56 %) are under the 60 % majority.
        assertEquals(true, keepTurned(before, lines(0f, "Kreditkarte", "MwSt 8.1%") + lines(90f, "Hofweissbad", "Gesamt 419.70")))
    }

    @Test
    fun countsLettersAndDigits() {
        assertEquals(15, readableCharacters(lines(0f, "Gesamt 419.70", "A.B. 12")))
    }
}
