"""Draws report-data.zip, the backup that the report flows restore: the account Demo (EUR) with its expenses over four months,
five of them with photos, so that a report has several table pages and photo pages without anyone typing it in.

Usage: python3 maestro/data/report_data.py        (needs Pillow and DejaVu Sans Mono; the output is committed)

The ZIP is a backup of format 3 (see LedgerBackup.kt): manifest.txt, ledger.db and photos/. The database is made from the
schema JSON of the app, so it is exactly what Room creates; a later schema needs the migration of a restore that reads
older backups, which the flows then test too. Every name, text and number is invented. scripts/check-report.py reads the same
file to say what a report of it has to hold, so the data is written here only, in expenses().
"""
import io
import json
import sqlite3
import zipfile
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

import generate

HERE = Path(__file__).parent
SCHEMA = HERE.parent.parent / "app/schemas/app.sliptrail.data.LedgerDatabase/4.json"
CATEGORIES = ["Meals", "Lodging", "Transport", "Other"]
TAGS = ["Trip", "Business"]
MERCHANTS = ["Bäckerei Müller", "Kiosk Nord", "Markt Süd", "Tankstelle Ost", "Bahnhof Kiosk", "Apotheke Mitte", "Buchhandlung Weiss", "Imbiss Eck"]


def box(left: int, top: int, width: float, height: int, text: str) -> str:
    """A line of OCR text: its box is as tall as its font, as ML Kit reports it, not as tall as the ink of a row of dashes."""
    return f"{left} {top} {left + round(width)} {top + height} 0.0|{text}"


def ocr_lines(receipt: str) -> str:
    """The lines of a receipt as the OCR helper stores them (`left top right bottom angle|text`), placed where generate.py draws them."""
    out, y = [], generate.MARGIN
    for row in (generate.HERE / "receipts" / f"{receipt}.txt").read_text().rstrip("\n").split("\n"):
        big = row.startswith("^")
        text = row[1:] if big else row
        size = generate.SIZE * (2 if big else 1)
        font = ImageFont.truetype(generate.BOLD if big else generate.FONT, size)
        if text.strip():
            out.append(box(generate.MARGIN, y, font.getlength(text), size, text.strip()))
        y += generate.LEADING * (2 if big else 1)
    return "\n".join(out)


def bill() -> tuple[Image.Image, str]:
    """An A4 bill photographed whole: the text is so small that the report gives it a page of its own."""
    width, height, size, leading, margin = 1240, 1754, 13, 18, 60
    image = Image.new("RGB", (width, height), (252, 251, 248))
    draw = ImageDraw.Draw(image)
    font = ImageFont.truetype(generate.FONT, size)
    clauses = [
        "Die Rechnung ist innerhalb von 30 Tagen ohne Abzug zahlbar.",
        "Bei Zahlungsverzug werden Mahngebuehren von 20.00 EUR erhoben.",
        "Beanstandungen sind innerhalb von 14 Tagen schriftlich einzureichen.",
        "Der Verbrauch wurde nach Zaehlerstand abgerechnet, nicht geschaetzt.",
        "Alle Preise verstehen sich inklusive der gesetzlichen Mehrwertsteuer.",
    ]
    rows = ["STADTWERKE BEISPIEL - QUARTALSRECHNUNG", "Beispielweg 1, 8999 Musterhausen", ""]
    rows += [f"§ {i + 1:02d}  {clauses[i % len(clauses)]}" for i in range(60)]
    rows += ["", "Gesamtbetrag EUR 74.30", "TESTBELEG - KEIN ECHTER KAUF"]
    lines, y = [], margin
    for row in rows:
        if row:
            draw.text((margin, y), row, font=font, fill=(18, 18, 18))
            lines.append(box(margin, y, font.getlength(row), size, row))
        y += leading
    return image, "\n".join(lines)


def photos() -> dict[str, tuple[bytes, str]]:
    """The photo files by their name in the backup, each with the OCR lines of its page."""
    out = {}
    for name, receipt in (("cafe", "cafe"), ("dates", "dates"), ("hotel-1", "hotel-1"), ("hotel-2", "hotel-2")):
        data = io.BytesIO()
        Image.open(HERE / f"{name}.png").convert("RGB").save(data, "JPEG", quality=70)
        out[name] = (data.getvalue(), ocr_lines(receipt))
    image, text = bill()
    data = io.BytesIO()
    image.save(data, "JPEG", quality=70)
    out["bill"] = (data.getvalue(), text)
    return out


def expenses() -> list[dict]:
    """The expenses, by the columns of the table; `category`, `tags` and `photos` (names in photos()) are resolved when they are stored."""
    rows = []

    def add(date, time, minor, merchant, category=None, comment="", currency="EUR", rate=None, manual=0, share="1/1", tags=(), photos=()):
        rows.append(dict(date=date, time=time, amountMinor=minor, merchant=merchant, category=category, comment=comment, currency=currency,
                         rate=rate, rateManual=manual, share=share, tags=list(tags), photos=list(photos)))

    # November 2026, the month of the reports: two small expenses a day, then the special ones.
    for day in range(1, 31):
        for k in range(2):
            n = day * 2 + k
            add(f"2026-11-{day:02d}", f"{8 + 5 * k + day % 3:02d}:{(n * 7) % 60:02d}" if n % 3 else None, 350 + n * 137 % 4000,
                MERCHANTS[n % len(MERCHANTS)], [None, "Meals", "Transport", "Other"][n % 4])
    add("2026-11-04", "12:30", 1250, "Cafe Beispiel", "Meals", "Team coffee after the meeting", photos=["cafe"])
    add("2026-11-06", "09:15", 2680, "Kiosk Nord", "Transport", "Train tickets, both ways", photos=["dates"])
    add("2026-11-10", "18:05", 18900, "Hotel Muster", "Lodging", "Two nights, breakfast included", tags=["Trip"], photos=["hotel-1", "hotel-2"])
    add("2026-11-18", "10:00", 7430, "Stadtwerke Beispiel", "Other", "Quarterly bill, fine print", photos=["bill"])
    add("2026-11-12", "13:10", 4000, "Café Zürich", "Meals", "", currency="CHF", rate="1.05", tags=["Trip"])
    add("2026-11-14", "16:45", 10000, "Souk Beispiel", "Other", "A rate typed in by hand", currency="AED", rate="0.25", manual=1, tags=["Trip"])
    add("2026-11-20", "20:00", 8600, "Restaurant Gemeinsam", "Meals", "Split with a colleague", share="1/2")
    add("2026-11-22", None, 100, "=1+1", "Other", "Starts with an equals sign")
    add("2026-11-23", None, 520, "Imbiss Eck", "Meals", 'He said "two, please"\nand paid at once')
    # October and September 2026, December 2025: more periods, and the tags Trip and Business.
    for n in range(20):
        add(f"2026-10-{1 + n % 28:02d}", None, 900 + n * 211, MERCHANTS[n % len(MERCHANTS)], [None, "Meals", "Transport", "Other"][n % 4],
            tags=["Business"] if n % 5 == 0 else ["Trip"] if n % 7 == 0 else [])
    for n in range(6):
        add(f"2026-09-{3 + 4 * n:02d}", None, 1500 + n * 333, MERCHANTS[n], "Meals")
    for n in range(4):
        add(f"2025-12-{5 + 6 * n:02d}", None, 2000 + n * 250, MERCHANTS[n + 2], "Other")
    return rows


def database(rows: list[dict], names: dict[str, str]) -> bytes:
    """ledger.db: the tables of the schema JSON, filled. [names] gives the photo file names."""
    schema = json.loads(SCHEMA.read_text())["database"]
    db = sqlite3.connect(":memory:")
    for entity in schema["entities"]:
        for sql in [entity["createSql"]] + [index["createSql"] for index in entity.get("indices", [])]:
            db.execute(sql.replace("${TABLE_NAME}", entity["tableName"]))
    for sql in schema["setupQueries"]:
        db.execute(sql)
    db.execute(f"PRAGMA user_version = {schema['version']}")
    db.execute("INSERT INTO Account (id, name, currency) VALUES (1, 'Demo', 'EUR')")
    db.executemany("INSERT INTO Category (id, name) VALUES (?, ?)", enumerate(CATEGORIES, 1))
    db.executemany("INSERT INTO Tag (id, name) VALUES (?, ?)", enumerate(TAGS, 1))
    for id, row in enumerate(rows, 1):
        db.execute(
            "INSERT INTO Expense (id, accountId, date, time, amountMinor, currency, share, rate, rateManual, comment, merchant, categoryId)"
            " VALUES (?, 1, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            (id, row["date"], row["time"], row["amountMinor"], row["currency"], row["share"], row["rate"], row["rateManual"], row["comment"],
             row["merchant"], CATEGORIES.index(row["category"]) + 1 if row["category"] else None),
        )
        for position, photo in enumerate(row["photos"]):
            db.execute("INSERT INTO ExpensePhoto (expenseId, position, path, ocrText) VALUES (?, ?, ?, ?)", (id, position, names[photo][0], names[photo][1]))
        for tag in row["tags"]:
            db.execute("INSERT INTO ExpenseTag (expenseId, tagId) VALUES (?, ?)", (id, TAGS.index(tag) + 1))
    db.commit()
    db.execute("VACUUM")
    return db.serialize()


if __name__ == "__main__":
    pictures = photos()
    names = {name: (f"photos/demo-{name}.jpg", text) for name, (_, text) in pictures.items()}
    date_time = (2026, 12, 19, 0, 0, 0)

    def entry(zip_file, name, data, method):
        info = zipfile.ZipInfo(name, date_time)
        info.compress_type = method
        zip_file.writestr(info, data)

    with zipfile.ZipFile(HERE / "report-data.zip", "w") as backup:
        entry(backup, "manifest.txt", "format=3\nschema=4\napp=report-data\ncreated=2026-12-19T00:00:00Z\n", zipfile.ZIP_DEFLATED)
        entry(backup, "ledger.db", database(expenses(), names), zipfile.ZIP_DEFLATED)
        for name, (data, _) in pictures.items():
            entry(backup, names[name][0], data, zipfile.ZIP_STORED)
