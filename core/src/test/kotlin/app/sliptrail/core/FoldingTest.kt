package app.sliptrail.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class FoldingTest {
    @Test
    fun foldsToLowerCaseWithoutAccents() {
        assertEquals("arzte", folded("Ärzte"))
        assertEquals("arzte", folded("ÄRZTE"))
        assertEquals("cafe muller", folded("Café Müller"))
        // An accent written as a letter and a combining mark folds like the single letter.
        assertEquals("arzte", folded("A\u0308rzte"))
        assertEquals("strasse", folded("STRASSE"))
        assertEquals("strasse", folded("Straße"))
        assertEquals("lodz ol aeble", folded("Łódź Øl Æble"))
        assertEquals("istanbul", folded("İstanbul"))
    }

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
    fun readsZeroesBesideLettersAsO() {
        assertEquals(folded("Roma"), folded("R0ma"))
        assertEquals(folded("BOOKSHOP"), folded("B00KSHOP"))
        assertEquals(folded("Bookshop"), folded("B00kshop"))
        assertEquals(folded("Osteria"), folded("0steria"))
        assertEquals(folded("BISTRO"), folded("BISTR0"))
        assertEquals(folded("Zoo Beispiel"), folded("Z00 Beispiel"))
        // A zero beside a digit, or with no letter beside it, is part of a number.
        for (number in listOf("100g", "A100", "1000A", "Tisch 10", "12.50", "0 Bon", "A10B")) {
            assertEquals(number.lowercase(), folded(number), number)
        }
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
