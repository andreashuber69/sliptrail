package ledger.receipt.core.parser

import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals

class ShotsTest {
    private fun <T> field(value: T, confidence: Confidence = Confidence.HIGH) = Field(value, confidence, Evidence(emptyList(), "test"))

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

    @Test
    fun partsDifferWhenTheirValuesDoNotAndSayHowManyShotsAgreeWithTheKeptOne() {
        val readings = listOf(
            receipt(),
            receipt(total = field(BigDecimal("28.45")), date = field(date.minusDays(1))),
            receipt(total = field(BigDecimal("28.45"))),
        )
        assertEquals(listOf("date 2 of 3", "total 1 of 3"), disagreements(readings, 0))
        assertEquals(listOf("date 1 of 3", "total 2 of 3"), disagreements(readings, 1))
    }

    @Test
    fun aPartFoundInSomeShotsOnlyDiffers() {
        assertEquals(listOf("time 1 of 2"), disagreements(listOf(receipt(time = null), receipt()), 0))
        assertEquals(emptyList(), disagreements(listOf(receipt(time = null), receipt(time = null)), 1))
    }

    @Test
    fun confidenceAndTrailingZerosDoNotMakeAPartDiffer() {
        val readings = listOf(receipt(), receipt(total = field(BigDecimal("23.450"), Confidence.LOW)))
        assertEquals(emptyList(), disagreements(readings, 0))
        assertEquals(emptyList(), disagreements(listOf(receipt()), 0))
    }

    @Test
    fun theLogLineHoldsScoresDifferencesAndTheKeptShot() {
        val scores = listOf(ShotScore(3, 1), ShotScore(4, 0), ShotScore(3, 1))
        assertEquals("3 shots, 500 ms apart: scores 3/1 4/0 3/1, differ: time 2 of 3, total 1 of 3, kept 2", shotLogLine(scores, listOf("time 2 of 3", "total 1 of 3"), 1, 500))
        assertEquals("2 shots, 0 ms apart: scores 4/0 4/0, differ: none, kept 1", shotLogLine(listOf(ShotScore(4, 0), ShotScore(4, 0)), emptyList(), 0, 0))
    }
}
