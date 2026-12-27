#!/usr/bin/env python3
"""Checks a report that the app saved (a PDF, a CSV or a ZIP) against the data it was made from: the account Demo of
maestro/data/report-data.zip, which the report flows restore. Prints every difference and exits 1 if there is one.

usage: check-report.py pdf FILE PERIOD [--tag TAG] [--paper A4|Letter] [--margins H V] [--no-photos] [--language de] [--decimal-comma | --swiss]
       check-report.py csv FILE PERIOD [--tag TAG] [--semicolon] [--language de]    (a ZIP with the photos is read as such)
PERIOD is a month (2026-11), a year (2026) or days (2026-11-05..2026-11-20). --margins are in points. --language is the language of the
report (en, or de for the words and the months of the German one), --decimal-comma says that its amounts read 1.234,50 EUR, not 1,234.50 EUR
(the region of the app's language decides that, not the language of the report), --swiss that they read 1’234.50 or 1'234.50 EUR, as Android writes de-CH.
The CSV's values are the same in every language.

The PDF needs poppler's pdftotext, pdfinfo and pdfimages (Ubuntu: poppler-utils). What it holds is looked up in the text
and the images of each page, not judged by eye: the layout itself is the unit tests' business (ReportLayoutTest), apart from
words that lie on one another.
"""
import argparse
import csv
import io
import re
import shutil
import sqlite3
import subprocess
import sys
import tempfile
import unicodedata
import zipfile
import zlib
from dataclasses import dataclass
from decimal import ROUND_HALF_UP, Decimal
from fractions import Fraction
from pathlib import Path

DATA = Path(__file__).resolve().parent.parent / "maestro/data/report-data.zip"
PAPERS = {"A4": (595, 842, 25 / 25.4 * 72), "Letter": (612, 792, 72.0)}

@dataclass
class Words:
    """What a report says in one language (core's EnglishReportTexts and GermanReportTexts)."""
    title: str
    account: str
    period: str
    tag: str
    table: tuple[str, ...]
    total: str
    by_category: str
    no_category: str
    notes: tuple[str, str, str]
    page: str
    receipt_page: str
    photos: str
    header: list[str]
    months: list[str]


WORDS = {
    "en": Words("Expense report", "Account: {} ({})", "Period: {}", "Tag: {}", ("Date", "Note", "Amount", "InEUR"), "Total ({} expenses)",
                "By category", "No category", ("* Rate entered by hand.", "Other rates: ECB reference rate", "Amount is the whole receipt"),
                "Page {} of {}", "#{}, page {} of {}", "Photos",
                ["Date", "Time", "Merchant", "Category", "Tags", "Comment", "Receipt amount", "Receipt currency", "Share", "Rate",
                 "Account amount", "Account currency"],
                ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"]),
    "de": Words("Auslagenabrechnung", "Konto: {} ({})", "Zeitraum: {}", "Label: {}", ("Datum", "Notiz", "Betrag", "InEUR"), "Summe ({} Auslagen)",
                "Nach Kategorie", "Ohne Kategorie",
                ("* Kurs von Hand eingegeben.", "Übrige Kurse: Referenzkurs der EZB", "Der Betrag ist der ganze Beleg"),
                "Seite {} von {}", "#{}, Seite {} von {}", "Fotos",
                ["Datum", "Uhrzeit", "Händler", "Kategorie", "Labels", "Kommentar", "Belegbetrag", "Belegwährung", "Anteil", "Kurs",
                 "Kontobetrag", "Kontowährung"],
                ["Januar", "Februar", "März", "April", "Mai", "Juni", "Juli", "August", "September", "Oktober", "November", "Dezember"]),
}
words = WORDS["en"]
decimal_comma = swiss = False
problems: list[str] = []


def fail(message: str) -> None:
    problems.append(message)


def squash(text: str) -> str:
    """The text without any white space, and with ligatures such as the "fi" of a font written out: the extracted text breaks lines and
    spaces where a layout, not the data, says so, and keeps the font's glyphs. The curly apostrophe is the straight one, since Android's
    de-CH writes 1’234.50 on the emulators and 1'234.50 on a phone."""
    return re.sub(r"\s+", "", unicodedata.normalize("NFKC", text).replace("\u2019", "'"))


def money(minor: int, currency: str = "EUR") -> str:
    amount = f"{Decimal(minor) / 100:,.2f}"
    if swiss:
        amount = amount.replace(",", "\u2019")
    return f"{amount.translate(str.maketrans(',.', '.,')) if decimal_comma else amount} {currency}"


class Row:
    """An expense as the report counts it: [converted] is its share in EUR, in cents, rounded once like the app does."""

    def __init__(self, number, record, tags, photos):
        (self.id, self.date, self.time, self.amount, self.currency, self.share, self.rate, self.manual, self.merchant, self.comment,
         self.category) = record
        self.number, self.tags, self.photos = number, tags, photos
        fraction = Fraction(self.share)
        rate = Decimal(1) if self.currency == "EUR" else Decimal(self.rate)
        self.converted = int((Decimal(self.amount) * rate * fraction.numerator / fraction.denominator).quantize(Decimal(1), ROUND_HALF_UP))

    @property
    def amount_text(self) -> str:
        return money(self.amount, self.currency)

    def caption(self, index: int) -> str:
        """What the report prints above the photo of page [index] (from 0), without white space."""
        number = f"#{self.number}" if len(self.photos) == 1 else words.receipt_page.format(self.number, index + 1, len(self.photos))
        return squash(f"{number} · {self.date} · {self.amount_text}")


def expected_rows(period: str, tag: str | None) -> list[Row]:
    with tempfile.TemporaryDirectory() as folder:
        database = Path(folder) / "ledger.db"
        database.write_bytes(zipfile.ZipFile(DATA).read("ledger.db"))
        db = sqlite3.connect(database)
        if ".." in period:
            first, last = period.split("..")
        elif len(period) == 4:
            first, last = f"{period}-01-01", f"{period}-12-31"
        else:
            first, last = f"{period}-01", f"{period}-31"
        records = db.execute(
            "SELECT e.id, e.date, e.time, e.amountMinor, e.currency, e.share, e.rate, e.rateManual, e.merchant, e.comment, c.name FROM Expense e"
            " LEFT JOIN Category c ON c.id = e.categoryId WHERE e.date BETWEEN ? AND ? ORDER BY e.date, e.time IS NOT NULL, e.time, e.id",
            (first, last),
        ).fetchall()
        rows = []
        for record in records:
            tags = [name for (name,) in db.execute("SELECT t.name FROM Tag t JOIN ExpenseTag x ON x.tagId = t.id WHERE x.expenseId = ? ORDER BY t.name COLLATE NOCASE", (record[0],))]
            photos = [path for (path,) in db.execute("SELECT path FROM ExpensePhoto WHERE expenseId = ? ORDER BY position", (record[0],))]
            if tag is None or tag.lower() in (name.lower() for name in tags):
                rows.append((record, tags, photos))
        return [Row(number, record, tags, photos) for number, (record, tags, photos) in enumerate(rows, 1)]


def label(period: str) -> str:
    if ".." in period:
        return period.replace("..", " – ")
    return period if len(period) == 4 else f"{words.months[int(period[5:7]) - 1]} {period[:4]}"


def run(*command: str) -> subprocess.CompletedProcess:
    return subprocess.run(command, capture_output=True, text=True, encoding="utf-8")


def check_overlaps(path: str) -> None:
    """No two words of a page lie on one another: each box that pdftotext reports, against those that start before it ends."""
    for number, page in enumerate(run("pdftotext", "-bbox", path, "-").stdout.split("<page ")[1:], 1):
        words_on_page = re.findall(r'<word xMin="([\d.]+)" yMin="([\d.]+)" xMax="([\d.]+)" yMax="([\d.]+)">([^<]*)</word>', page)
        boxes = sorted((float(left), float(top), float(right), float(bottom), text) for left, top, right, bottom, text in words_on_page)
        for i, (left, top, right, bottom, text) in enumerate(boxes):
            for other_left, other_top, _, other_bottom, other in boxes[i + 1:]:
                if other_left >= right - 1:
                    break
                if min(bottom, other_bottom) - max(top, other_top) > min(bottom - top, other_bottom - other_top) / 2:
                    fail(f"Page {number}: “{text}” and “{other}” overlap")


def check_pdf(path: str, period: str, tag: str | None, paper: str, margins: tuple[float, float] | None, photos: bool) -> None:
    for tool in ("pdftotext", "pdfinfo", "pdfimages"):
        if not shutil.which(tool):
            sys.exit(f"{tool} is missing: install poppler-utils (see Part 3 of docs/TESTING.md)")
    rows = expected_rows(period, tag)
    width, height, usual = PAPERS[paper]
    horizontal, vertical = margins or (usual, usual)

    # The file is whole: a PDF that ends where it says it ends, which poppler reads without complaint.
    data = Path(path).read_bytes()
    if not data.startswith(b"%PDF-") or not data.rstrip().endswith(b"%%EOF"):
        fail("The file is not a PDF that ends with %%EOF")
    if data.count(b"%%EOF") != 1:
        fail(f"The file has {data.count(b'%%EOF')} times %%EOF: the tail of an older, longer file follows the report")
    info = run("pdfinfo", path)
    if info.stderr.strip():
        fail(f"pdfinfo complains: {info.stderr.strip()[:300]}")
    pages = int(m[1]) if (m := re.search(r"^Pages:\s+(\d+)", info.stdout, re.M)) else 0
    size = re.search(r"^Page size:\s+([\d.]+) x ([\d.]+) pts", info.stdout, re.M)
    if not size or abs(float(size[1]) - width) > 1 or abs(float(size[2]) - height) > 1:
        fail(f"The page size is {size[1] + ' x ' + size[2] if size else 'unknown'}, not {width} x {height} ({paper})")

    texts = run("pdftotext", "-layout", path, "-").stdout.split("\f")[:pages]
    if len(texts) != pages or pages == 0:
        fail(f"{pages} pages, but {len(texts)} of text")
    everything = squash("".join(texts))
    first = texts[0] if texts else ""

    # What the first page says about the report, and the rows of the table, each with its number, date, merchant and amounts.
    for line in (words.title, words.account.format("Demo", "EUR"), words.period.format(label(period))) + ((words.tag.format(tag),) if tag else ()):
        if squash(line) not in squash(first):
            fail(f"The first page lacks “{line}”")
    table_pages = set()
    for row in rows:
        for number, text in enumerate(texts):
            line = next((l for l in text.splitlines() if re.match(rf"\s*{row.number}\s+{row.date}\b", l)), None)
            if line is None:
                continue
            table_pages.add(number)
            for what, wanted in (("merchant", row.merchant), ("amount", row.amount_text), ("amount in EUR", money(row.converted))):
                if wanted and squash(wanted) not in squash(line):
                    fail(f"Row {row.number} ({row.date}): {what} “{wanted}” is not on its line: {line.strip()[:120]}")
            break
        else:
            fail(f"Row {row.number} ({row.date}) is not in the table")
    last_table_page = max(table_pages, default=0)
    if len(rows) > 60 and last_table_page < 1:
        fail("A table of this size should run over onto a second page")
    for number in range(last_table_page + 1):
        for word in words.table:
            if word not in squash(texts[number]):
                fail(f"Table page {number + 1} lacks the header word “{word}”")

    # The total, the by-category block that adds up to it, the footnotes.
    total = sum(row.converted for row in rows)
    if squash(f"{words.total.format(len(rows))}{money(total)}") not in everything:
        fail(f"No “{words.total.format(len(rows))} {money(total)}”")
    by_category: dict[str | None, int] = {}
    for row in rows:
        by_category[row.category] = by_category.get(row.category, 0) + row.converted
    if any(by_category):
        if squash(words.by_category) not in everything:
            fail(f"No “{words.by_category}” block")
        for category, minor in by_category.items():
            if squash(f"{category or words.no_category}{money(minor)}") not in everything:
                fail(f"{words.by_category}: no “{category or words.no_category} {money(minor)}”")
    notes = {words.notes[0]: any(r.currency != "EUR" and r.manual for r in rows),
             words.notes[1]: any(r.currency != "EUR" and not r.manual for r in rows),
             words.notes[2]: any(r.share != "1/1" for r in rows)}
    for note, wanted in notes.items():
        if (squash(note) in everything) != wanted:
            fail(f"The footnote “{note}” {'is missing' if wanted else 'should not be there'}")

    # The footer of every page.
    footer = squash(f"Demo · {label(period)}")
    for number, text in enumerate(texts, 1):
        if footer not in squash(text) or squash(words.page.format(number, pages)) not in squash(text):
            fail(f"Page {number} lacks its footer “Demo · {label(period)}” and “{words.page.format(number, pages)}”")

    # The photos: one image for each, in the pages after the table, each with its caption and the comment below it.
    wanted = [(row, index, name) for row in rows for index, name in enumerate(row.photos)] if photos else []
    listed = [line.split() for line in run("pdfimages", "-list", path).stdout.splitlines()[2:]]
    images = [int(parts[0]) for parts in listed if len(parts) > 2 and parts[2] == "image"]
    if len(images) != len(wanted):
        fail(f"{len(images)} images, {len(wanted)} expected")
    captions: dict[int, int] = {}
    order: list[int] = []
    for row, index, name in wanted:
        where = [n for n, text in enumerate(texts, 1) if row.caption(index) in squash(text)]
        if len(where) != 1 or where[0] <= last_table_page + 1:
            fail(f"The caption of page {index + 1} of #{row.number} ({row.date}) should be on one photo page, it is on {where}")
            continue
        captions[where[0]] = captions.get(where[0], 0) + 1
        order.append(where[0])
        if index == 0 and row.comment and squash(row.comment) not in squash(texts[where[0] - 1]):
            fail(f"The comment “{row.comment}” is not on the photo page {where[0]} of #{row.number}, which reads: {squash(texts[where[0] - 1])[:300]}")
        if name.endswith("bill.jpg") and images.count(where[0]) != 1:
            fail(f"The bill with the fine print should have a page of its own, but page {where[0]} has {images.count(where[0])} images")
    if order != sorted(order):
        fail(f"The photos are not in the order of the table: their pages are {order}")
    for number, count in captions.items():
        if images.count(number) != count:
            fail(f"Page {number} has {images.count(number)} images for {count} captions")
    if len(wanted) > 2 and max(captions.values(), default=0) != 2:
        fail("No page has two photos")

    # The margins: no text outside them, and some of it at them.
    boxes = [tuple(float(v) for v in m) for m in re.findall(r'xMin="([\d.]+)" yMin="([\d.]+)" xMax="([\d.]+)" yMax="([\d.]+)"', run("pdftotext", "-bbox", "-f", "1", "-l", "1", path, "-").stdout)]
    if boxes:
        left, right = min(b[0] for b in boxes), max(b[2] for b in boxes)
        top, bottom = min(b[1] for b in boxes), max(b[3] for b in boxes)
        if abs(left - horizontal) > 3 or abs(right - (width - horizontal)) > 3:
            fail(f"The text spans {left:.1f} to {right:.1f}; the margin of {horizontal:.1f} says {horizontal:.1f} to {width - horizontal:.1f}")
        if top < vertical - 1 or bottom > height - vertical / 2 + 4:
            fail(f"The text spans {top:.1f} to {bottom:.1f} down; the margin of {vertical:.1f} allows {vertical:.1f} to {height - vertical / 2:.1f}")
    else:
        fail("No words on the first page")
    check_overlaps(path)
    if problems:
        print("What pdftotext reads on page 1:")
        print("\n".join(first.splitlines()[:45]))
    print(f"{path}: {pages} pages, {len(rows)} expenses, {len(images)} images")


def guard(text: str) -> str:
    """The text as a CSV cell holds it: an apostrophe in front if a spreadsheet would run it as a formula."""
    return "'" + text if text.lstrip(" ")[:1] in tuple("=+-@\t\r\n") else text


def check_csv(path: str, period: str, tag: str | None, semicolon: bool) -> None:
    rows = expected_rows(period, tag)
    data = Path(path).read_bytes()
    names: list[str] = []
    if data.startswith(b"PK"):
        archive = zipfile.ZipFile(path)
        names = archive.namelist()
        for info in archive.infolist():
            try:
                archive.read(info)
            except (zipfile.BadZipFile, zlib.error) as e:
                fail(f"{info.filename} cannot be read ({e}): method {info.compress_type}, {info.compress_size} bytes packed of {info.file_size}")
                return
        data = archive.read("expenses.csv")
        wanted = ["expenses.csv"] + [f"photos/{row.number}-{i + 1}.jpg" for row in rows for i in range(len(row.photos))]
        if sorted(names) != sorted(wanted):
            fail(f"The ZIP holds {names}, expected {wanted}")
        for name in names:
            if name.endswith(".jpg") and not archive.read(name).startswith(b"\xff\xd8\xff"):
                fail(f"{name} is not a JPEG")
    if not data.startswith(b"\xef\xbb\xbf"):
        fail("The CSV has no byte-order mark, so Excel would misread the umlauts")
    text = data.decode("utf-8-sig")
    if text.count("\r\n") < len(rows) + 1:
        fail("The lines do not end with CRLF")
    cells = list(csv.reader(io.StringIO(text, newline=""), delimiter=";" if semicolon else ","))
    header, body = cells[0], cells[1:]
    if header != words.header + ([words.photos] if names else []):
        fail(f"The header is {header}")
    if len(body) != len(rows):
        fail(f"{len(body)} rows, {len(rows)} expected")
    for row, cell in zip(rows, body):
        fraction = Fraction(row.share)
        share = (Decimal(fraction.numerator) / fraction.denominator).quantize(Decimal("0.0001"), ROUND_HALF_UP).normalize()
        expected = [row.date, row.time or "", guard(row.merchant), guard(row.category or ""), guard(", ".join(row.tags)), guard(row.comment),
                    f"{Decimal(row.amount) / 100:.2f}", row.currency, format(share, "f"), "" if row.currency == "EUR" else row.rate,
                    f"{Decimal(row.converted) / 100:.2f}", "EUR"]
        if names:
            expected.append(" ".join(f"photos/{row.number}-{i + 1}.jpg" for i in range(len(row.photos))))
        if cell != expected:
            fail(f"Row {row.number}: {cell} instead of {expected}")
    total = sum(Decimal(cell[10]) for cell in body if len(cell) > 10)
    if total != Decimal(sum(row.converted for row in rows)) / 100:
        fail(f"The account amounts add up to {total}, not the report's total")
    print(f"{path}: {len(body)} rows" + (f", {len(names) - 1} photos" if names else ""))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("kind", choices=["pdf", "csv"])
    parser.add_argument("file")
    parser.add_argument("period")
    parser.add_argument("--tag")
    parser.add_argument("--paper", choices=list(PAPERS), default="A4")
    parser.add_argument("--margins", nargs=2, type=float)
    parser.add_argument("--no-photos", action="store_true")
    parser.add_argument("--semicolon", action="store_true")
    parser.add_argument("--language", choices=list(WORDS), default="en")
    parser.add_argument("--decimal-comma", action="store_true")
    parser.add_argument("--swiss", action="store_true")
    args = parser.parse_args()
    words, decimal_comma, swiss = WORDS[args.language], args.decimal_comma, args.swiss
    if args.kind == "pdf":
        check_pdf(args.file, args.period, args.tag, args.paper, tuple(args.margins) if args.margins else None, not args.no_photos)
    else:
        check_csv(args.file, args.period, args.tag, args.semicolon)
    for problem in problems[:25]:
        print(f"FAIL {problem[:400]}")
    if len(problems) > 25:
        print(f"... and {len(problems) - 25} more")
    sys.exit(1 if problems else 0)
