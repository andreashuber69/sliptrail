package ledger.receipt.core.rates

import com.sun.net.httpserver.HttpServer
import java.math.BigDecimal
import java.net.InetAddress
import java.net.InetSocketAddress
import java.time.LocalDate
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class FrankfurterClientTest {
    private val date = LocalDate.of(2026, 12, 1)
    private val requests = mutableListOf<String>()
    private var status = 200
    private var body = ""
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
        createContext("/") { exchange ->
            requests += exchange.requestURI.toString()
            val bytes = body.toByteArray()
            exchange.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            if (bytes.isNotEmpty()) exchange.responseBody.use { it.write(bytes) }
            exchange.close()
        }
        start()
    }
    private val client = FrankfurterClient("http://localhost:${server.address.port}")

    @AfterTest
    fun stop() = server.stop(0)

    private fun answer(status: Int, body: String = "") {
        this.status = status
        this.body = body
    }

    private fun ok(date: String = "2026-12-01", base: String = "CHF", quote: String = "EUR", rate: String = "1.0710") =
        answer(200, """{"date": "$date", "base": "$base", "quote": "$quote", "rate": $rate}""")

    private fun lookup() = client.rate(date, "CHF", "EUR")

    @Test
    fun asksTheEcbForOneRateOfOneDay() {
        ok()
        lookup()
        assertEquals(listOf("/v2/providers/ecb/rate/CHF/EUR?date=2026-12-01"), requests)
    }

    @Test
    fun keepsEveryDigitOfTheRate() {
        ok(rate = "1.0710")
        assertEquals(RateResult.Found(BigDecimal("1.0710")), lookup())
        ok(rate = "0.00251")
        assertEquals(RateResult.Found(BigDecimal("0.00251")), lookup())
    }

    @Test
    fun acceptsTheRateOfAnEarlierWorkingDay() {
        ok(date = "2026-11-27")
        assertEquals(RateResult.Found(BigDecimal("1.0710")), lookup())
        ok(date = "2026-11-24") // A week earlier is the limit.
        assertEquals(RateResult.Found(BigDecimal("1.0710")), lookup())
    }

    @Test
    fun rejectsARateThatIsTooOldOrFromTheFuture() {
        ok(date = "2026-11-23")
        assertEquals(RateResult.None, lookup())
        ok(date = "2026-12-02")
        assertEquals(RateResult.None, lookup())
    }

    @Test
    fun treatsMissingDataAsNoRate() {
        answer(404, """{"message": "no data"}""")
        assertEquals(RateResult.None, lookup())
        answer(422, """{"message": "invalid"}""")
        assertEquals(RateResult.None, lookup())
    }

    @Test
    fun treatsABusyServerAsFailure() {
        answer(503, """{"message": "busy"}""")
        assertEquals(RateResult.Failed, lookup())
        answer(500)
        assertEquals(RateResult.Failed, lookup())
        answer(429)
        assertEquals(RateResult.Failed, lookup())
    }

    @Test
    fun treatsNonsenseAsFailure() {
        for (nonsense in listOf(
            "",
            "<html>",
            "[]",
            """{"date": "2026-12-01", "base": "CHF", "quote": "EUR"}""",
            """{"date": "2026-12-01", "base": "CHF", "quote": "EUR", "rate": "abc"}""",
            """{"date": "2026-12-01", "base": "CHF", "quote": "EUR", "rate": null}""",
            """{"date": "2026-12-01", "base": "CHF", "quote": "EUR", "rate": 0}""",
            """{"date": "2026-12-01", "base": "CHF", "quote": "EUR", "rate": -1.07}""",
            """{"date": "soon", "base": "CHF", "quote": "EUR", "rate": 1.07}""",
            """{"date": "2026-12-01", "base": "CHF", "quote": "EUR", "rate": {"x": 1}}""",
        )) {
            answer(200, nonsense)
            assertEquals(RateResult.Failed, lookup(), nonsense)
        }
    }

    @Test
    fun treatsAnAnswerForOtherCurrenciesAsFailure() {
        ok(base = "EUR")
        assertEquals(RateResult.Failed, lookup())
        ok(quote = "GBP")
        assertEquals(RateResult.Failed, lookup())
    }

    @Test
    fun treatsNoConnectionAsFailure() {
        server.stop(0)
        assertEquals(RateResult.Failed, lookup())
    }

    @Test
    fun refusesWhatIsNotACurrencyCode() {
        assertFailsWith<IllegalArgumentException> { client.rate(date, "CH/F", "EUR") }
        assertFailsWith<IllegalArgumentException> { client.rate(date, "CHF", "eur") }
        assertEquals(emptyList(), requests)
    }
}
