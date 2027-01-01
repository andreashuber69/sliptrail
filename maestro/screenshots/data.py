"""Draws screenshots.zip, the backup that the screenshot walk restores (screenshots.sh): accounts that show every state the
screens have, from debts between the people of a household to reports that wait, are paid or are rejected.

Usage: python3 maestro/screenshots/data.py OUTPUT.zip        (the Python standard library only; nothing is committed)

The ZIP is a backup of format 3 and the schema of the app (as report_data.py makes it); the photos are those of report-data.zip.
Every name, text and number is invented. The expense of the duplicate warning has the day of the run.
"""
import json
import sqlite3
import sys
import tempfile
import zipfile
from datetime import date, datetime, timezone
from pathlib import Path

HERE = Path(__file__).parent
SCHEMA = HERE.parent.parent / "app/schemas/app.sliptrail.data.LedgerDatabase/5.json"
PHOTOS = ["photos/demo-cafe.jpg", "photos/demo-hotel-1.jpg", "photos/demo-hotel-2.jpg"]

USER, ANNA, BEN, CLARA = 1, 2, 3, 4
FAMILY, WORK, HOLIDAY, EMPTY, DONE = 1, 2, 3, 4, 5
CATEGORIES = ["Essen", "Unterkunft", "Transport", "Sonstiges", "Versicherungen und Gebühren"]
TAGS = ["Reise", "Geschäftlich", "Weihnachtsgeschenke"]


class Ledger:
    def __init__(self) -> None:
        schema = json.loads(SCHEMA.read_text())["database"]
        self.version = schema["version"]
        self.db = sqlite3.connect(":memory:")
        for entity in schema["entities"]:
            for sql in [entity["createSql"]] + [index["createSql"] for index in entity.get("indices", [])]:
                self.db.execute(sql.replace("${TABLE_NAME}", entity["tableName"]))
        for sql in schema["setupQueries"]:
            self.db.execute(sql)
        self.db.execute(f"PRAGMA user_version = {self.version}")

    def insert(self, table: str, **values) -> int:
        columns = ", ".join(values)
        marks = ", ".join("?" * len(values))
        return self.db.execute(f"INSERT INTO {table} ({columns}) VALUES ({marks})", list(values.values())).lastrowid

    def expense(self, account: int, day: str, minor: int, merchant: str, *, time: str | None = None, currency: str, category: str | None = None,
                paid_by: int | None = None, comment: str = "", rate: str | None = None, manual: int = 0, share: str = "1/1",
                report: int | None = None, not_reimbursed: int = 0, hidden: int = 0, tags: tuple[str, ...] = (), photos: tuple[str, ...] = (),
                removed: int = 0) -> int:
        id = self.insert(
            "Expense", accountId=account, date=day, time=time, amountMinor=minor, currency=currency, share=share, rate=rate, rateManual=manual,
            comment=comment, merchant=merchant, categoryId=CATEGORIES.index(category) + 1 if category else None, paidById=paid_by,
            reportId=report, notReimbursed=not_reimbursed, hidden=hidden,
        )
        for position, path in enumerate(photos):
            self.insert("ExpensePhoto", expenseId=id, position=position, path=path, ocrText=self.text[path], removed=removed)
        for tag in tags:
            self.insert("ExpenseTag", expenseId=id, tagId=TAGS.index(tag) + 1)
        return id

    def report(self, day: str, total: int, state: str) -> int:
        return self.insert("SubmittedReport", accountId=WORK, date=day, totalMinor=total, state=state, resubmitted=0)

    def payback(self, account: int, day: str, giver: int | None, receiver: int, total: int, expenses: list[int], report: int | None = None) -> None:
        id = self.insert("Payback", accountId=account, date=day, fromId=giver, toId=receiver, totalMinor=total, reportId=report)
        for expense in expenses:
            self.insert("PaybackExpense", paybackId=id, expenseId=expense)

    def bytes(self) -> bytes:
        self.db.commit()
        self.db.execute("VACUUM")
        return self.db.serialize()


def fill(ledger: Ledger) -> None:
    for id, name in ((USER, ""), (ANNA, "Anna-Katharina"), (BEN, "Ben"), (CLARA, "Clara")):
        ledger.insert("Person", id=id, name=name)
    for id, name in enumerate(CATEGORIES, 1):
        ledger.insert("Category", id=id, name=name)
    for id, name in enumerate(TAGS, 1):
        ledger.insert("Tag", id=id, name=name)
    for id, name, currency, tracking in (
        (FAMILY, "Familie", "CHF", "ACCOUNT_PAYS"),
        (WORK, "Spesen Büro", "EUR", "USER_PAYS"),
        (HOLIDAY, "Ferienwohnung Graubünden", "CHF", "OFF"),
        (EMPTY, "Neu", "EUR", "OFF"),
        (DONE, "Erledigt", "CHF", "ACCOUNT_PAYS"),
    ):
        ledger.insert("Account", id=id, name=name, currency=currency, tracking=tracking)
    cafe, hotel_1, hotel_2 = PHOTOS
    e = ledger.expense

    # The household: the account pays, and a person only now and then.
    e(FAMILY, "2026-12-27", 1250, "Bäckerei Müller", time="08:15", currency="CHF", category="Essen", comment="Brötchen für den Sonntag",
      tags=("Reise",), photos=(cafe,))
    e(FAMILY, "2026-12-22", 18900, "Hotel Muster", time="18:05", currency="CHF", category="Unterkunft", paid_by=USER, photos=(hotel_1, hotel_2),
      tags=("Reise",))
    e(FAMILY, "2026-12-20", 4820, "Buchhandlung am Marktplatz Müller & Söhne", currency="CHF", category="Sonstiges", paid_by=ANNA,
      tags=("Weihnachtsgeschenke",))
    e(FAMILY, "2026-12-18", 4000, "Café Zürich", time="13:10", currency="EUR", category="Essen", paid_by=USER)
    e(FAMILY, "2026-12-15", 10000, "Souk Beispiel", currency="AED", category="Sonstiges", rate="0.24", manual=1, share="1/2",
      comment="Ein Kurs von Hand: Gewürze, Tee und zwei Schalen, geteilt mit den Nachbarn aus dem zweiten Stock")
    e(FAMILY, "2026-12-12", 780, "Kiosk Nord", currency="CHF", paid_by=BEN, not_reimbursed=1)
    e(FAMILY, "2026-12-08", 5640, "Imbiss Eck", currency="CHF", category="Essen", paid_by=ANNA)
    imbiss = ledger.db.execute("SELECT max(id) FROM Expense").fetchone()[0]
    ledger.payback(FAMILY, "2026-12-09", None, USER, 5640, [imbiss])
    station = e(FAMILY, "2026-12-05", 8420, "Tankstelle Ost", currency="CHF", category="Transport", paid_by=USER)
    ledger.payback(FAMILY, "2026-12-07", None, USER, 8420, [station])
    e(FAMILY, "2026-11-21", 3350, "Markt Süd", currency="CHF", category="Essen")
    e(FAMILY, "2025-12-14", 690, "Kiosk Nord", currency="CHF")
    pharmacy = e(FAMILY, "2026-11-28", 2360, "Apotheke Mitte", currency="CHF", paid_by=ANNA, hidden=1, photos=(cafe,), removed=1)
    ledger.payback(FAMILY, "2026-11-30", None, ANNA, 2360, [pharmacy])

    # The employer: the user pays, and hands in reports.
    rejected = ledger.report("2026-11-02", 6400, "REJECTED")
    e(WORK, "2026-10-14", 6400, "Restaurant Beispiel", currency="EUR", category="Essen", paid_by=USER, report=rejected, comment="Kundentermin")
    paid = ledger.report("2026-11-16", 12350, "PAID")
    first = e(WORK, "2026-11-03", 4350, "Bahnhof Kiosk", currency="EUR", category="Transport", paid_by=USER, report=paid)
    second = e(WORK, "2026-11-05", 8000, "Hotel Muster", currency="EUR", category="Unterkunft", paid_by=USER, report=paid, photos=(hotel_1, hotel_2))
    e(WORK, "2026-11-06", 900, "Markt Süd", currency="EUR", paid_by=USER, report=paid, not_reimbursed=1)
    ledger.payback(WORK, "2026-11-23", None, USER, 12350, [first, second], report=paid)
    waiting = ledger.report("2026-12-01", 5600, "OPEN")
    e(WORK, "2026-11-24", 2100, "Bäckerei Müller", currency="EUR", category="Essen", paid_by=USER, report=waiting)
    e(WORK, "2026-11-25", 3500, "Taxi Beispiel", currency="CHF", category="Transport", paid_by=USER, report=waiting)
    open_ = ledger.report("2026-12-14", 9240, "OPEN")
    e(WORK, "2026-12-02", 5440, "Büromarkt Weiss", currency="EUR", category="Sonstiges", paid_by=USER, report=open_, tags=("Geschäftlich",))
    e(WORK, "2026-12-03", 3800, "Apotheke Mitte", currency="EUR", category="Versicherungen und Gebühren", paid_by=ANNA, report=open_)
    e(WORK, "2026-12-16", 7600, "Restaurant Gemeinsam", time="20:00", currency="EUR", category="Essen", paid_by=USER, tags=("Geschäftlich",),
      comment="Team-Essen zum Jahresende")
    e(WORK, "2026-12-17", 1320, "Parkhaus Zentrum", currency="EUR", category="Transport", paid_by=USER)
    e(WORK, "2026-12-19", 25000, "Messestand Beispiel", currency="EUR", category="Sonstiges")

    # Accounts without reimbursements, with an expense of the day for the duplicate warning: its merchant is typed again, so plain ASCII.
    e(HOLIDAY, date.today().isoformat(), 990, "Kiosk Beispiel", currency="CHF", category="Essen")
    e(HOLIDAY, "2026-12-21", 13500, "Skiverleih Alpina", currency="CHF", category="Sonstiges", tags=("Reise",))
    e(HOLIDAY, "2026-12-23", 6210, "Dorfladen", time="17:30", currency="CHF", category="Essen", photos=(cafe,))
    e(DONE, "2026-11-11", 1500, "Kiosk Nord", currency="CHF", paid_by=USER, hidden=1)
    finished = ledger.db.execute("SELECT max(id) FROM Expense").fetchone()[0]
    ledger.payback(DONE, "2026-11-12", None, USER, 1500, [finished])


def main(output: str) -> None:
    with zipfile.ZipFile(HERE.parent / "data/report-data.zip") as source:
        photos = {name: source.read(name) for name in PHOTOS}
        with tempfile.NamedTemporaryFile() as file:
            file.write(source.read("ledger.db"))
            file.flush()
            old = sqlite3.connect(file.name)
            texts = {name: old.execute("SELECT ocrText FROM ExpensePhoto WHERE path = ?", (name,)).fetchone()[0] for name in PHOTOS}
    ledger = Ledger()
    ledger.text = texts
    fill(ledger)
    now = datetime.now(timezone.utc)
    manifest = f"format=3\nschema={ledger.version}\napp=screenshots\ncreated={now:%Y-%m-%dT%H:%M:%SZ}\n"
    with zipfile.ZipFile(output, "w") as backup:
        for name, data, method in [("manifest.txt", manifest.encode(), zipfile.ZIP_DEFLATED), ("ledger.db", ledger.bytes(), zipfile.ZIP_DEFLATED)] + [
            (name, data, zipfile.ZIP_STORED) for name, data in photos.items()
        ]:
            info = zipfile.ZipInfo(name, now.timetuple()[:6])
            info.compress_type = method
            backup.writestr(info, data)


if __name__ == "__main__":
    main(sys.argv[1])
