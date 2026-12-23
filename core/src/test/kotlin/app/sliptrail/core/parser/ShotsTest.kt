package app.sliptrail.core.parser

import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals

class ShotsTest {
    private fun <T> field(value: T, confidence: Confidence = Confidence.HIGH) = Field(value, confidence, Evidence(emptyList(), Reason(Reason.Key.ONLY_DATE)))

    private val date = LocalDate.of(2026, 12, 11)

    private fun receipt(
        date: Field<LocalDate>? = field(this.date),
        time: Field<LocalTime>? = field(LocalTime.of(18, 22)),
        total: Field<BigDecimal>? = field(BigDecimal("23.45")),
        currency: Field<String>? = field("CHF"),
    ) = ParsedReceipt(date, time, total, currency)

    @Test
    fun scoreCountsHighFieldsAndMissingOnes() {
        assertEquals(ShotScore(4, 0), scoreOf(receipt()))
        assertEquals(ShotScore(2, 1), scoreOf(receipt(time = null, total = field(BigDecimal.ONE, Confidence.MEDIUM))))
        assertEquals(ShotScore(0, 4), scoreOf(ParsedReceipt(null, null, null, null)))
    }

    @Test
    fun scoreLeavesTheMerchantOut() {
        assertEquals(ShotScore(4, 0), scoreOf(receipt().copy(merchant = field("Beispiel"))))
        assertEquals(ShotScore(0, 4), scoreOf(ParsedReceipt(null, null, null, null, field("Beispiel"))))
    }

    @Test
    fun theMostHighFieldsWinEvenWithMoreMissing() {
        val scores = listOf(ShotScore(2, 0), ShotScore(3, 1), ShotScore(1, 0))
        assertEquals(1, bestShot(scores))
    }

    @Test
    fun theFewestMissingBreakTheTieAndTheFirstBreaksTheRest() {
        assertEquals(2, bestShot(listOf(ShotScore(3, 1), ShotScore(3, 1), ShotScore(3, 0))))
        assertEquals(0, bestShot(listOf(ShotScore(3, 1), ShotScore(3, 1), ShotScore(2, 0))))
        assertEquals(0, bestShot(listOf(ShotScore(0, 4))))
    }
}
