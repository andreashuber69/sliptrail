"""Draws large-report.zip, a backup of format 3 with the account Demo and a month of expenses that all show the large A4 bill of
report-data.zip as their photo, so that a report of the month asks for a page and a large bitmap for every one of them.

Usage: python3 maestro/data/large_report.py OUTPUT.zip        (the Python standard library only; the flow's pre.sh runs it, nothing is committed)

The ZIP is made like report-data.zip (report_data.py): the database comes from the schema JSON of the app. One photo file holds
all the pages, since a page is a row that names a file. Every name, text and number is invented.
"""
import json
import sqlite3
import sys
import tempfile
import zipfile
from pathlib import Path

HERE = Path(__file__).parent
SCHEMA = HERE.parent.parent / "app/schemas/app.sliptrail.data.LedgerDatabase/4.json"
PHOTO = "photos/demo-bill.jpg"
EXPENSES = 400


def database(ocr_text: str) -> bytes:
    schema = json.loads(SCHEMA.read_text())["database"]
    db = sqlite3.connect(":memory:")
    for entity in schema["entities"]:
        for sql in [entity["createSql"]] + [index["createSql"] for index in entity.get("indices", [])]:
            db.execute(sql.replace("${TABLE_NAME}", entity["tableName"]))
    for sql in schema["setupQueries"]:
        db.execute(sql)
    db.execute(f"PRAGMA user_version = {schema['version']}")
    db.execute("INSERT INTO Account (id, name, currency) VALUES (1, 'Demo', 'EUR')")
    for id in range(1, EXPENSES + 1):
        db.execute(
            "INSERT INTO Expense (id, accountId, date, time, amountMinor, currency, share, rate, rateManual, comment, merchant, categoryId)"
            " VALUES (?, 1, ?, NULL, ?, 'EUR', '1/1', NULL, 0, '', ?, NULL)",
            (id, f"2026-11-{1 + id % 28:02d}", 1000 + id, f"Stadtwerke Beispiel {id}"),
        )
        db.execute("INSERT INTO ExpensePhoto (expenseId, position, path, ocrText) VALUES (?, 0, ?, ?)", (id, PHOTO, ocr_text))
    db.commit()
    db.execute("VACUUM")
    return db.serialize()


def main(output: str) -> None:
    with zipfile.ZipFile(HERE / "report-data.zip") as source:
        photo = source.read(PHOTO)
        with tempfile.NamedTemporaryFile() as file:
            file.write(source.read("ledger.db"))
            file.flush()
            ocr_text = sqlite3.connect(file.name).execute("SELECT ocrText FROM ExpensePhoto WHERE path = ?", (PHOTO,)).fetchone()[0]
    with zipfile.ZipFile(output, "w") as backup:
        for name, data, method in (
            ("manifest.txt", "format=3\nschema=4\napp=large-report\ncreated=2026-12-19T00:00:00Z\n".encode(), zipfile.ZIP_DEFLATED),
            ("ledger.db", database(ocr_text), zipfile.ZIP_DEFLATED),
            (PHOTO, photo, zipfile.ZIP_STORED),
        ):
            info = zipfile.ZipInfo(name, (2026, 12, 19, 0, 0, 0))
            info.compress_type = method
            backup.writestr(info, data)


if __name__ == "__main__":
    main(sys.argv[1])
