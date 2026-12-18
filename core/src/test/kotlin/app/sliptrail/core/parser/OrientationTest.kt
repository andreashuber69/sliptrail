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
        assertEquals(true, turnedReadsAsWell(before, lines(0f, *page)))
        // A dense page reads alike either way, give or take a few characters of noise.
        assertEquals(true, turnedReadsAsWell(before, lines(0f, "Hofweissbad", "Gesamt 419.70", "Kreditkarte", "MwSt")))
        assertEquals(true, turnedReadsAsWell(before, lines(0f, *page, "Z")))
        assertEquals(true, turnedReadsAsWell(emptyList(), emptyList()))
    }

    @Test
    fun dropsATurnedPhotoThatReadsClearlyWorse() {
        val before = lines(90f, *page)
        assertEquals(false, turnedReadsAsWell(before, lines(0f, "Hofweissbad", "Gesamt")))
        assertEquals(false, turnedReadsAsWell(before, emptyList()))
    }

    @Test
    fun countsLettersAndDigits() {
        assertEquals(15, readableCharacters(lines(0f, "Gesamt 419.70", "A.B. 12")))
    }
}
