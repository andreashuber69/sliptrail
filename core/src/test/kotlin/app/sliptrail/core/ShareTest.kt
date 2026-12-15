package app.sliptrail.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShareTest {
    @Test
    fun theWholeReceiptIsOneOverOne() {
        assertEquals("1/1", Share.ALL.toString())
        assertTrue(Share.ALL.isAll)
        assertEquals(Share.ALL, Share.of(3, 3))
        assertFalse(Share.of(1, 2)!!.isAll)
    }

    @Test
    fun offersTheFourPresets() {
        assertEquals(listOf("1/2", "1/3", "2/3", "1/4"), Share.PRESETS.map { it.toString() })
    }

    @Test
    fun threeQuartersIsNoPresetButStillValid() {
        val threeQuarters = checkNotNull(Share.parse("3/4"))
        assertFalse(threeQuarters in Share.PRESETS)
        assertEquals("3/4", threeQuarters.toString())
        assertEquals(7500L, threeQuarters.of(10000L))
    }

    @Test
    fun reducesToLowestTerms() {
        assertEquals(Share.of(1, 2), Share.of(2, 4))
        assertEquals("2/3", Share.of(4, 6).toString())
        assertEquals(Share.of(1, 2).hashCode(), Share.of(50, 100).hashCode())
    }

    @Test
    fun acceptsAtMostOneAndAtMostTheLargestDenominator() {
        assertEquals("99/100", Share.of(99, 100).toString())
        for ((numerator, denominator) in listOf(0 to 3, -1 to 3, 4 to 3, 1 to 0, 1 to 101, 101 to 101, 1 to -3)) {
            assertNull(Share.of(numerator, denominator), "$numerator/$denominator")
        }
    }

    @Test
    fun readsWhatItPrints() {
        for (share in Share.PRESETS + Share.ALL + Share.of(7, 12)!!) assertEquals(share, Share.parse(share.toString()))
        assertEquals(Share.of(2, 5), Share.parse(" 2 / 5 "))
        assertEquals(Share.of(1, 2), Share.parse("2/4"))
    }

    @Test
    fun refusesWhatIsNoShare() {
        for (text in listOf("", "1", "1/", "/3", "1/3/4", "0.33", "1/3.5", "-1/3", "+1/3", "1/-3", "a/b", "4/3", "0/3", "1/101", "1/1000", "１/３")) {
            assertNull(Share.parse(text), text)
        }
    }

    @Test
    fun takesTheShareOfAnAmountRoundedHalfUp() {
        assertEquals(1000L, Share.ALL.of(1000))
        assertEquals(333L, Share.of(1, 3)!!.of(1000))
        assertEquals(667L, Share.of(2, 3)!!.of(1000))
        assertEquals(3L, Share.of(1, 2)!!.of(5))
        assertEquals(2L, Share.of(1, 2)!!.of(3))
        assertEquals(Long.MAX_VALUE / 2 + 1, Share.of(1, 2)!!.of(Long.MAX_VALUE))
    }
}
