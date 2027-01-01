package app.sliptrail.core.report

import app.sliptrail.core.Share
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigDecimal
import java.nio.file.Files
import java.time.YearMonth
import java.util.zip.ZipInputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ExpenseCsvTest {
    private val november = ReportPeriod.Month(YearMonth.of(2026, 11))
    private val root = Files.createTempDirectory("csv-test").toFile()
    private val filesDir = root.resolve("files").apply { mkdirs() }

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    private fun report(vararg expenses: ReportExpense, currency: String = "EUR") =
        buildReport("Travel", currency, november, expenses.toList())

    private fun csv(report: ExpenseReport, delimiter: CsvDelimiter = CsvDelimiter.COMMA) =
        ByteArrayOutputStream().also { writeCsv(report, delimiter, it) }.toByteArray()

    private fun text(bytes: ByteArray) = String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")

    /** The cells of every line, as RFC 4180 reads them. */
    private fun parse(csv: String, separator: Char = ','): List<List<String>> {
        val lines = mutableListOf<List<String>>()
        var cells = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < csv.length) {
            val c = csv[i]
            when {
                quoted && c == '"' && csv.getOrNull(i + 1) == '"' -> cell.append('"').also { i++ }
                quoted && c == '"' -> quoted = false
                quoted -> cell.append(c)
                c == '"' -> quoted = true
                c == separator -> cells.add(cell.toString()).also { cell.clear() }
                c == '\r' && csv.getOrNull(i + 1) == '\n' -> {
                    cells.add(cell.toString())
                    cell.clear()
                    lines.add(cells)
                    cells = mutableListOf()
                    i++
                }
                else -> cell.append(c)
            }
            i++
        }
        assertTrue(cell.isEmpty() && cells.isEmpty() && !quoted, "The CSV ends in the middle of a line")
        return lines
    }

    private fun rows(vararg expenses: ReportExpense, delimiter: CsvDelimiter = CsvDelimiter.COMMA) =
        parse(text(csv(report(*expenses), delimiter)), delimiter.char).drop(1)

    @Test
    fun theHeadingsComeFromTheTextsThatAreGiven() {
        val german = object : ReportTexts by EnglishReportTexts {
            override val csvHeadings = List(12) { "Spalte ${it + 1}" }
            override val csvPhotos = "Fotos"
        }

        val plain = ByteArrayOutputStream().also { writeCsv(report(), CsvDelimiter.SEMICOLON, it, german) }.toByteArray()
        val zip = ByteArrayOutputStream().also { writeCsvZip(report(), CsvDelimiter.SEMICOLON, filesDir, it, german) }.toByteArray()

        assertEquals("Spalte 1;Spalte 2;Spalte 3;Spalte 4;Spalte 5;Spalte 6;Spalte 7;Spalte 8;Spalte 9;Spalte 10;Spalte 11;Spalte 12\r\n", text(plain))
        val entry = ZipInputStream(ByteArrayInputStream(zip)).use { it.nextEntry; String(it.readBytes(), Charsets.UTF_8) }
        assertEquals("\uFEFFSpalte 1;Spalte 2;Spalte 3;Spalte 4;Spalte 5;Spalte 6;Spalte 7;Spalte 8;Spalte 9;Spalte 10;Spalte 11;Spalte 12;Fotos\r\n", entry)
    }

    @Test
    fun writesAHeaderAndOneLinePerExpense() {
        val lunch = expense(
            1, "2026-11-03", 1250, time = "12:30", comment = "Lunch", merchant = "Bäckerei Müller", category = "Meals", tags = listOf("work", "trip"),
        )
        val hotel = expense(2, "2026-11-05", 2000, "CHF", rate = "1.0710", typed = true)
        assertEquals(
            "Date,Time,Merchant,Category,Tags,Comment,Receipt amount,Receipt currency,Share,Rate,Account amount,Account currency\r\n" +
                "2026-11-03,12:30,Bäckerei Müller,Meals,\"work, trip\",Lunch,12.50,EUR,1,,12.50,EUR\r\n" +
                "2026-11-05,,,,,,20.00,CHF,1,1.071,21.42,EUR\r\n",
            text(csv(report(hotel, lunch))),
        )
    }

    @Test
    fun startsWithAByteOrderMarkSoThatExcelReadsUmlauts() {
        assertContentEquals(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte(), 'D'.code.toByte()), csv(report()).take(4).toByteArray())
    }

    @Test
    fun separatesWithTheChosenDelimiterAndQuotesOnlyWhatNeedsIt() {
        val tricky = expense(1, "2026-11-03", 100, merchant = "A, B", comment = "x;y")
        assertEquals("A, B", rows(tricky, delimiter = CsvDelimiter.SEMICOLON)[0][2])
        assertEquals("x;y", rows(tricky)[0][5])
        val line = text(csv(report(tricky), CsvDelimiter.COMMA)).lines()[1]
        assertTrue(line.contains("\"A, B\",") && line.contains(",x;y,"), line)
        val semicolons = text(csv(report(tricky), CsvDelimiter.SEMICOLON)).lines()[1]
        assertTrue(semicolons.contains(";A, B;") && semicolons.contains(";\"x;y\";"), semicolons)
    }

    @Test
    fun quotesQuotesLineBreaksAndKeepsUmlauts() {
        val comment = "Er sagte \"Grüße\",\r\nnoch ein Satz\nund noch einer; Ärzte ß €"
        val written = rows(expense(1, "2026-11-03", 100, comment = comment))
        assertEquals(comment, written[0][5])
        assertEquals(12, written[0].size)
        assertEquals(1, written.size)
    }

    @Test
    fun putsAnApostropheBeforeTextThatASpreadsheetWouldRunAsAFormula() {
        for (start in listOf("=1+1", "+49 30", "-5%", "@SUM(A1)", "\tx", "\nx", "\rx", "  =1+1")) {
            val row = rows(expense(1, "2026-11-03", 100, comment = start, merchant = start, category = start, tags = listOf(start)))[0]
            for (index in 2..5) assertEquals("'$start", row[index], "cell $index of ${start.replace("\t", "\\t")}")
        }
        for (harmless in listOf("a=b", "1-2", "'x", "x@y", " Lunch", "")) {
            val row = rows(expense(1, "2026-11-03", 100, comment = harmless, merchant = harmless))[0]
            assertEquals(harmless, row[5])
            assertEquals(harmless, row[2])
        }
    }

    @Test
    fun writesDatesAndTimesInIsoFormat() {
        val row = rows(expense(1, "2026-11-03", 100, "ISK", rate = "0.0072", time = "09:05"))[0]
        assertEquals(listOf("2026-11-03", "09:05"), row.take(2))
        assertEquals("", rows(expense(1, "2026-11-03", 100))[0][1])
    }

    @Test
    fun leavesRateAndAmountEmptyWhilePending() {
        val written = rows(expense(1, "2026-11-03", 1000, "CHF"), expense(2, "2026-11-04", 500))
        assertEquals(listOf("10.00", "CHF", "1", "", "", "EUR"), written[0].subList(6, 12))
        assertEquals(listOf("5.00", "EUR", "1", "", "5.00", "EUR"), written[1].subList(6, 12))
    }

    @Test
    fun ignoresTheRateOfAnExpenseInTheAccountCurrency() {
        assertEquals("", rows(expense(1, "2026-11-03", 1000, rate = "1.5"))[0][9])
    }

    @Test
    fun writesTheShareAsADecimalAndCountsOnlyIt() {
        val written = rows(
            expense(1, "2026-11-01", 3000, share = checkNotNull(Share.of(1, 3))),
            expense(2, "2026-11-02", 3000, share = checkNotNull(Share.of(2, 3))),
            expense(3, "2026-11-03", 3000, share = checkNotNull(Share.of(1, 2))),
            expense(4, "2026-11-04", 3000),
        )
        assertEquals(listOf("0.3333", "0.6667", "0.5", "1"), written.map { it[8] })
        assertEquals(listOf("30.00", "30.00", "30.00", "30.00"), written.map { it[6] })
        assertEquals(listOf("10.00", "20.00", "15.00", "30.00"), written.map { it[10] })
    }

    @Test
    fun leavesCategoryAndTagsEmptyForAnExpenseWithoutThem() {
        val row = rows(expense(1, "2026-11-03", 100))[0]
        assertEquals(listOf("", "", ""), row.subList(2, 5))
    }

    @Test
    fun writesTheFractionDigitsOfEachCurrency() {
        val written = rows(expense(1, "2026-11-03", 1234, "KWD", rate = "3.1"), expense(2, "2026-11-04", 1234, "ISK", rate = "0.0072"))
        assertEquals(listOf("1.234", "KWD"), written[0].subList(6, 8))
        assertEquals(listOf("1234", "ISK"), written[1].subList(6, 8))
        assertEquals("3.83", written[0][10])
        assertEquals("8.88", written[1][10])
        val inIsk = parse(text(csv(report(expense(1, "2026-11-03", 1000, "EUR", rate = "150"), currency = "ISK")))).drop(1)
        assertEquals(listOf("10.00", "EUR", "1", "150", "1500", "ISK"), inIsk[0].subList(6, 12))
    }

    @Test
    fun addsUpToTheTotalOfThePdf() {
        val report = report(
            expense(1, "2026-11-01", 3333, share = checkNotNull(Share.of(1, 3))),
            expense(2, "2026-11-02", 2599, "CHF", rate = "1.0714"),
            expense(3, "2026-11-03", 9999, "CHF"),
            expense(4, "2026-11-04", 1010, "USD", rate = "0.8623", share = checkNotNull(Share.of(3, 4))),
            expense(5, "2026-11-05", 777),
        )
        val written = parse(text(csv(report))).drop(1)
        val sum = written.sumOf { it[10].ifEmpty { "0" }.let(::BigDecimal) }
        assertEquals(BigDecimal(report.totalMinor).movePointLeft(2), sum)
        assertEquals(1, report.pendingCount)
        assertEquals("", written[2][10])
    }

    private fun photo(path: String, content: String) = filesDir.resolve(path).apply {
        parentFile.mkdirs()
        writeText(content)
    }

    private fun unzip(bytes: ByteArray): Map<String, ByteArray> = buildMap {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) put((zip.nextEntry ?: break).name, zip.readAllBytes())
        }
    }

    @Test
    fun putsEveryPageOfEveryExpenseInTheZipUnderTheNameItsRowGives() {
        photo("photos/a.jpg", "first photo")
        photo("photos/b.jpg", "second photo")
        photo("photos/c.jpg", "third photo")
        val report = report(
            expense(1, "2026-11-02", 500, pages = listOf(PhotoPage("photos/b.jpg"), PhotoPage("photos/c.jpg"))),
            expense(2, "2026-11-01", 300, photo = "photos/a.jpg"),
            expense(3, "2026-11-03", 200),
        )
        val out = ByteArrayOutputStream()
        val contents = writeCsvZip(report, CsvDelimiter.SEMICOLON, filesDir, out)
        assertEquals(CsvZipContents(photos = 3, missingPhotos = 0), contents)
        val entries = unzip(out.toByteArray())
        assertEquals(listOf("expenses.csv", "photos/1-1.jpg", "photos/2-1.jpg", "photos/2-2.jpg"), entries.keys.toList())
        assertEquals("first photo", String(entries.getValue("photos/1-1.jpg")))
        assertEquals("second photo", String(entries.getValue("photos/2-1.jpg")))
        assertEquals("third photo", String(entries.getValue("photos/2-2.jpg")))
        val table = parse(text(entries.getValue("expenses.csv")), ';')
        assertEquals("Photos", table[0].last())
        assertEquals(13, table[0].size)
        assertEquals(listOf("photos/1-1.jpg", "photos/2-1.jpg photos/2-2.jpg", ""), table.drop(1).map { it.last() })
        assertEquals(listOf("2026-11-01", "2026-11-02", "2026-11-03"), table.drop(1).map { it[0] })
        assertContentEquals(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()), entries.getValue("expenses.csv").take(3).toByteArray())
    }

    @Test
    fun countsAPageThatIsMissingAndLeavesItOutOfTheRow() {
        photo("photos/a.jpg", "first photo")
        root.resolve("outside.jpg").writeText("not ours")
        val report = report(
            expense(1, "2026-11-01", 500, pages = listOf(PhotoPage("photos/gone.jpg"), PhotoPage("photos/a.jpg"))),
            expense(2, "2026-11-02", 300, photo = "../outside.jpg"),
            expense(3, "2026-11-03", 200, photo = "photos"),
        )
        val out = ByteArrayOutputStream()
        val contents = writeCsvZip(report, CsvDelimiter.COMMA, filesDir, out)
        assertEquals(CsvZipContents(photos = 1, missingPhotos = 3), contents)
        val entries = unzip(out.toByteArray())
        assertEquals(listOf("expenses.csv", "photos/1-2.jpg"), entries.keys.toList())
        assertEquals(listOf("photos/1-2.jpg", "", ""), parse(text(entries.getValue("expenses.csv"))).drop(1).map { it.last() })
    }

    @Test
    fun leavesOutAPageWhosePhotoWasRemovedWithoutCountingItAsMissing() {
        photo("photos/a.jpg", "first photo")
        val report = report(
            // The file of a removed photo is gone; one that is still there stays out as well.
            expense(1, "2026-11-01", 500, pages = listOf(PhotoPage("photos/gone.jpg", removed = true), PhotoPage("photos/a.jpg", removed = true))),
            expense(2, "2026-11-02", 300, photo = "photos/a.jpg"),
        )
        val out = ByteArrayOutputStream()
        val contents = writeCsvZip(report, CsvDelimiter.COMMA, filesDir, out)
        assertEquals(CsvZipContents(photos = 1, missingPhotos = 0), contents)
        val entries = unzip(out.toByteArray())
        assertEquals(listOf("expenses.csv", "photos/2-1.jpg"), entries.keys.toList())
        assertEquals(listOf("", "photos/2-1.jpg"), parse(text(entries.getValue("expenses.csv"))).drop(1).map { it.last() })
    }

    @Test
    fun hasNoPhotosColumnWithoutPhotos() {
        val table = parse(text(csv(report(expense(1, "2026-11-01", 500, photo = "photos/a.jpg")))))
        assertEquals(12, table[0].size)
        assertEquals(12, table[1].size)
    }

    @Test
    fun anEmptyReportHasOnlyTheHeader() {
        assertEquals(1, parse(text(csv(report()))).size)
        val out = ByteArrayOutputStream()
        assertEquals(CsvZipContents(0, 0), writeCsvZip(report(), CsvDelimiter.COMMA, filesDir, out))
        assertEquals(listOf("expenses.csv"), unzip(out.toByteArray()).keys.toList())
    }
}
