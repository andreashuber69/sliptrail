"""Turns an unpacked backup (ledger.db and photos/) into the inputs of the comparison: ML Kit's stored lines
(mlkit.in) and the stored values (truth.json). Receipts are named r<expense id>.
usage: export_backup.py <unpacked-backup-dir> <out-dir>"""
import json
import os
import re
import sqlite3
import sys

backup, out = sys.argv[1:3]
os.makedirs(out, exist_ok=True)
today = re.search(r'created=(\d{4}-\d\d-\d\d)', open(f'{backup}/manifest.txt').read())[1]
db = sqlite3.connect(f'{backup}/ledger.db')
truth = {}
with open(f'{out}/mlkit.in', 'w') as f:
    for id, date, time, minor, currency, photo, ocr in db.execute(
        'select id, date, time, amountMinor, currency, photoPath, ocrText from Expense'
        ' where photoPath is not null and ocrText is not null order by id'
    ):
        name = f'r{id:02d}'
        truth[name] = dict(date=date, time=time, total=minor, currency=currency, photo=os.path.abspath(f'{backup}/{photo}'))
        f.write(f'=== {name} {today}\n{ocr}\n')
json.dump(truth, open(f'{out}/truth.json', 'w'), indent=1)
print(f'{len(truth)} receipts, today = {today}')
