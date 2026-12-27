package app.sliptrail.core.parser

import app.sliptrail.core.parser.Confidence.LOW
import app.sliptrail.core.parser.Confidence.MEDIUM
import app.sliptrail.core.parser.Reason.Key
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class LogoTest {
    private fun reading(name: String?, confidence: Confidence = LOW, key: Key = Key.NAME_FIRST_LINE) =
        ParsedReceipt(null, null, null, Field("CHF", LOW, Evidence(emptyList(), Reason(Key.NO_SIGN))), name?.let { Field(it, confidence, Evidence(emptyList(), Reason(key))) })

    @Test
    fun aGuessFromTheTextMayBeBetteredByTheLogo() {
        assertTrue(reading(null).mayHaveLogo)
        assertTrue(reading("Herr").mayHaveLogo)
        assertFalse(reading("Musterwerk AG", key = Key.NAME_PAYEE).mayHaveLogo)
        assertFalse(reading("MUSTERWERK", MEDIUM, Key.NAME_LARGEST).mayHaveLogo)
    }

    @Test
    fun largePrintOrAPayeeInThePictureReplacesTheGuessAndStaysOne() {
        val text = reading("Herr")
        for (picture in listOf(
            reading("MUSTERWERK", MEDIUM, Key.NAME_LARGEST), reading("MUSTERWERK", LOW, Key.NAME_AS_LARGE), reading("Musterwerk AG", LOW, Key.NAME_PAYEE),
        )) {
            val merchant = text.withNameOf(picture.copy(currency = null))
            assertEquals(text.copy(merchant = picture.merchant?.copy(confidence = LOW)), merchant)
        }
    }

    @Test
    fun aPictureWithoutLargePrintChangesNothing() {
        val text = reading("Herr")
        assertSame(text, text.withNameOf(reading("Seite")))
        assertSame(text, text.withNameOf(reading(null)))
        // Better than no name.
        assertEquals("Musterwerk", reading(null).withNameOf(reading("Musterwerk")).merchant?.value)
    }

    @Test
    fun aPictureThatIsNotUprightChangesNothing() {
        val rows = listOf("^   MUSTERWERK", "", "Leistungen im ganzen Monat Dezember", "Max Beispiel", "8001 Musterstadt", "Total CHF 39.00")
        val text = reading("Herr")
        assertEquals("MUSTERWERK", text.withLogo(drawReceipt(rows, 0.0, 1)).merchant?.value)
        for (angle in listOf(-90.0, 90.0, 180.0)) assertSame(text, text.withLogo(drawReceipt(rows, angle, 1)), "$angle°")
    }
}
