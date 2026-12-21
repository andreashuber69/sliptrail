package app.sliptrail.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class FoldingTest {
    @Test
    fun ignoresCaseForEveryLetter() {
        assertEquals(folded("Ärzte"), folded("ärzte"))
        assertEquals(folded("BÄCKEREI Müller"), folded("Bäckerei müller"))
    }

    @Test
    fun ignoresAccents() {
        assertEquals(folded("Café Zürich"), folded("CAFE ZURICH"))
        assertEquals("cafe", folded("Cafe\u0301"))
        assertEquals(folded("Crème brûlée"), folded("Creme brulee"))
    }

    @Test
    fun spellsOutLettersThatDoNotDecompose() {
        assertEquals(folded("Straße"), folded("STRASSE"))
        assertEquals(folded("Ørsted"), folded("Orsted"))
        assertEquals(folded("Łódź Æble"), folded("Lodz Aeble"))
        assertEquals(folded("İstanbul"), folded("istanbul"))
    }

    @Test
    fun ignoresTheSpacesAroundButNotInsideTheText() {
        assertEquals(folded("Migros"), folded("  Migros\n"))
        assertNotEquals(folded("Co Op"), folded("CoOp"))
    }

    @Test
    fun emptyAndBlankAreTheSame() {
        assertEquals("", folded(""))
        assertEquals("", folded(" \t"))
    }

    @Test
    fun otherLettersStayApart() {
        assertNotEquals(folded("Migros"), folded("Coop"))
        assertNotEquals(folded("Strase"), folded("Straße"))
    }
}
