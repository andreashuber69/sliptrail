package ledger.receipt.core.parser

import java.text.Normalizer

/**
 * Lower case without accents, so that keywords match whether or not OCR kept the diacritics:
 * "Rückgeld" and "Ruckgeld" both become "ruckgeld", "Do zapłaty" becomes "do zaplaty".
 */
internal fun normalize(text: String): String = buildString {
    for (c in Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)) {
        when (c) {
            in '̀'..'ͯ' -> {}
            'ł' -> append('l')
            'ø' -> append('o')
            'đ', 'ð' -> append('d')
            'æ' -> append("ae")
            'œ' -> append("oe")
            'ß' -> append("ss")
            'þ' -> append("th")
            else -> append(c)
        }
    }
}

/**
 * Whole words or phrases in normalized text. A phrase's words may be split by spaces, dots or
 * dashes, or not at all.
 */
internal class Keywords(vararg val words: String) {
    private val regex = Regex(
        words.sortedByDescending { it.length }.joinToString("|", "(?<![\\p{L}\\p{N}])(?:", ")(?!\\p{L})") { word ->
            word.split(' ').joinToString("[\\s.\\-]*") { Regex.escape(it) }
        },
    )

    fun find(normalized: String): String? = regex.find(normalized)?.value

    operator fun contains(normalized: String) = regex.containsMatchIn(normalized)

    /** How many different keywords the text holds. */
    fun count(normalized: String) = regex.findAll(normalized).map { it.value }.distinct().count()
}

// The amount to pay, in the languages of the target countries.
internal val strongTotal = Keywords(
    "zu zahlen", "zahlbetrag", "endbetrag", "endsumme", "gesamtbetrag", "gesamtsumme", "rechnungsbetrag", "zu bezahlen",
    "a payer", "net a payer", "total ttc", "montant du",
    "totale complessivo", "da pagare", "totale euro",
    "a pagar", "importe total",
    "te betalen",
    "amount due", "balance due", "total due", "to pay", "grand total",
    "do zaplaty",
    "k uhrade", "na uhradu", "k platbe",
    "fizetendo",
    "de plata", "total de plata",
    "att betala", "a betale", "at betale", "til greidslu",
    "maksettava", "kokku tasuda", "tasuda", "apmaksai", "moketi", "za placilo", "za platiti", "sveukupno",
)

internal val total = Keywords(
    "summe", "gesamt", "betrag", "belob",
    "total", "totale", "totaal", "montant", "importe", "bedrag", "amount",
    "suma", "razem", "celkem", "celkom", "spolu", "osszesen", "osszeg",
    "summa", "totalt", "sum", "i alt", "samtals", "alls",
    "yhteensa", "kokku", "kopa", "is viso", "skupaj", "ukupno",
)

internal val subtotal = Keywords(
    "zwischensumme", "zw summe", "subtotal", "sub total", "sous total", "subtotale", "totale parziale", "subtotaal",
    "tussentotaal", "suma czesciowa", "mezisoucet", "medzisucet", "reszosszeg", "delsumma", "mellemsum", "subtotalt",
    "valisumma", "vahesumma", "starpsumma", "tarpine suma", "vmesna vsota", "medjuzbroj", "sprzedaz opodatkowana",
)

// Lines that show an amount but not the receipt's total: savings, discounts, loyalty points.
internal val notTotal = Keywords(
    "rabatt", "ersparnis", "gespart", "sie sparen", "discount", "savings", "you saved", "remise", "economie", "sconto",
    "risparmio", "descuento", "ahorro", "korting", "rabat", "sleva", "zlava", "kedvezmeny", "reducere", "alennus",
    "allahindlus", "atlaide", "nuolaida", "popust", "afslattur", "punkte", "points", "punti", "bonus", "pfand ruckgabe",
)

// Words for value-added tax and net amounts. "inkl. MwSt" and the like are removed first (see [withoutIncluded]).
internal val tax = Keywords(
    "mwst", "ust", "mehrwertsteuer", "steuer", "netto", "vat", "tax", "tva", "taxe", "ht", "base", "iva", "imponibile",
    "imponible", "di cui", "davon", "darin", "enthalten", "btw", "ptu", "dph", "zaklad", "afa", "moms", "varav",
    "heraf",
    "mva", "herav", "vsk", "alv", "km", "kaibemaks", "pvn", "pvm", "ddv", "pdv", "osnovica", "osnova", "net",
)

private val includedBefore = listOf(
    "inkl", "incl", "inklusive", "inclusive", "including", "inc", "inclus", "incluse", "incluido", "incluida", "inclusa",
    "compresa", "inclusief",
)
private val includedAfter = listOf("inclus", "incluse", "incluido", "incluida", "incluidos", "inclusa", "included", "inbegrepen")

private val included = Regex(
    "(?<!\\p{L})(?:${includedBefore.joinToString("|")})\\.?\\s*\\S+" +
        "|\\S+\\s+(?:${includedAfter.joinToString("|")})(?!\\p{L})",
)

/** The text without phrases such as "inkl. MwSt" or "TVA incluse", which belong to the total, not the tax. */
internal fun withoutIncluded(normalized: String) = included.replace(normalized, " ")

internal val cash = Keywords(
    "bar", "barzahlung", "bargeld", "gegeben", "cash", "tendered", "especes", "espece", "recu", "contanti", "contante",
    "importo pagato", "efectivo", "entregado", "dinheiro", "numerario", "contant", "gotowka", "hotove", "hotovost",
    "keszpenz", "numerar", "kontant", "kontanter", "kateinen", "sularaha", "skaidra nauda", "grynieji", "grynais",
    "gotovina", "reidufe",
)

internal val card = Keywords(
    "karte", "ec", "girocard", "kartenzahlung", "visa", "mastercard", "maestro", "v pay", "vpay", "card", "carte",
    "carte bancaire", "cb", "carta", "bancomat", "pagobancomat", "pagamento elettronico", "elettronico", "tarjeta",
    "pin", "pinnen", "pinbetaling", "debit", "credit", "kort", "bankkort", "dankort", "betalkort", "kortbetalning",
    "karta", "kartou", "kartya", "bankkartya", "kortti", "pankkikortti", "kaart", "bankkaart", "bancontact", "kartica",
    "amex", "contactless", "eft pos", "twint", "multibanco", "blik", "greidslukort", "kreditkort", "debetkort", "karti", "kartes",
    "korti", "bankomat",
)

internal val change = Keywords(
    "ruckgeld", "wechselgeld", "zuruck", "change", "change due", "rendu", "monnaie", "a rendre", "resto", "cambio",
    "vuelta", "devolucion", "troco", "wisselgeld", "terug", "retour", "reszta", "vraceno", "vratit", "vydavok",
    "visszajaro", "rest", "vaxel", "tilbake", "veksel", "byttepenge", "retur", "vaihtoraha", "takaisin", "tagasi",
    "atlikums", "izdots", "graza", "vracilo", "povrat", "til baka", "skiptimynt",
)

internal val dateLabel = Keywords(
    "datum", "date", "data", "fecha", "dato", "datums", "kuupaev", "paivays", "pvm", "dags", "dagsetning",
)

internal val timeLabel = Keywords(
    "zeit", "uhrzeit", "uhr", "time", "heure", "ora", "hora", "tijd", "czas", "godzina", "cas", "ido", "tid", "kl",
    "klo",
    "kell", "laiks", "laikas", "vrijeme", "timi", "ura",
)

// A date that isn't the purchase date: validity, expiry, return deadlines.
internal val otherDate = Keywords(
    "gultig", "gultig bis", "bis", "valid", "valable", "expiry", "expires", "exp", "ablauf", "mhd", "best before",
    "scadenza", "caduca", "vence", "geldig", "wazne", "platnost", "ervenyes", "valabil", "giltig", "gyldig",
    "voimassa", "kehtib", "deriga", "galioja", "veljavno", "vrijedi", "gildir", "umtausch", "ruckgabe", "return",
    // Due dates and deadlines, which only a receipt scanned late can leave in the past.
    "fallig", "faellig", "zahlbar", "due", "payable", "echeance", "frist", "einlosbar", "einloesbar", "splatnost",
    "termin platnosci", "esedekesseg", "forfald", "forfall", "erapaiva", "vervaldatum",
)

// Opening hours, whose times aren't the purchase time.
internal val openingHours = Keywords(
    "offnungszeiten", "geoffnet", "opening hours", "open", "horaires", "orario", "horario", "openingstijden",
    "godziny otwarcia", "oteviraci doba", "nyitvatartas", "program", "oppettider", "apningstider", "abningstider",
    "aukioloajat", "avatud", "darba laiks", "darbo laikas", "delovni cas", "radno vrijeme", "opnunartimi",
)

/** Every word and phrase that the lists above and "inkl." look for, as written (normalized). */
internal val keywordWords: List<String> = listOf(
    strongTotal, total, subtotal, notTotal, tax, cash, card, change, dateLabel, timeLabel, otherDate, openingHours,
).flatMap { it.words.asList() } + includedBefore + includedAfter
