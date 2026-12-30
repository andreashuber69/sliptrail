package app.sliptrail.core.report

import java.time.LocalDate

/** The report in German, in the terms that the owner approved: Auslage (expense), Beleg (receipt), Label (tag), Anteil (share), Seite (page). */
object GermanReportTexts : ReportTexts {
    override val title = "Auslagenabrechnung"
    override val date = "Datum"
    override val note = "Notiz"
    override val amount = "Betrag"
    override val share = "Anteil"
    override val rate = "Kurs"

    override fun inCurrency(currency: String) = "In $currency"

    override fun account(name: String, currency: String) = "Konto: $name ($currency)"

    override fun owedTo(name: String?) = if (name == null) "Mir geschuldet" else "$name geschuldet"

    override fun period(period: String) = "Zeitraum: $period"

    override fun tag(name: String) = "Label: $name"

    override fun created(date: LocalDate) = "Erstellt: $date"
    override val noExpenses = "Keine Auslagen in diesem Zeitraum."
    override val ratePending = "Kurs ausstehend"

    override fun pendingNote(count: Int) =
        "${expenses(count)} ohne Wechselkurs ${if (count == 1) "ist" else "sind"} noch nicht in der Summe."
    override val shareNote = "Der Betrag ist der ganze Beleg; in der Summe zählt nur sein Anteil."
    override val typedRateNote = "* Kurs von Hand eingegeben."
    override val ecbRateNote = "Übrige Kurse: Referenzkurs der EZB vom Belegdatum oder vom letzten Tag davor, für den es einen gibt."

    override fun total(count: Int) = "Summe (${expenses(count)})"
    override val byCategory = "Nach Kategorie"
    override val noCategory = "Ohne Kategorie"

    override fun receiptPage(number: Int, page: Int, pages: Int) = "#$number, Seite $page von $pages"

    override fun shareCaption(share: String) = "Anteil $share"
    override val photoUnavailable = "Foto nicht verfügbar"

    override fun pageOf(page: Int, pages: Int) = "Seite $page von $pages"

    override val csvHeadings = listOf(
        "Datum", "Uhrzeit", "Händler", "Kategorie", "Labels", "Kommentar", "Belegbetrag", "Belegwährung", "Anteil", "Kurs", "Kontobetrag",
        "Kontowährung",
    )
    override val csvPhotos = "Fotos"

    // German: one for exactly 1, else other.
    private fun expenses(count: Int) = if (count == 1) "1 Auslage" else "$count Auslagen"
}
