#!/usr/bin/env bash
# The CSV and the PDF of what is owed to Mia hold her two expenses and no other, and add up to 52.50 EUR; the PDF's
# heading says whom they are owed to.
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
for extension in csv pdf; do
  file=$(adb shell "ls /sdcard/Download/Household-*.$extension" | tr -d '\r' | head -1)
  adb pull "$file" "$tmp/owed.$extension" > /dev/null || { echo "No $extension"; exit 1; }
done
python3 - "$tmp/owed.csv" <<'PYTHON' || exit 1
import csv, sys
from decimal import Decimal
with open(sys.argv[1], encoding="utf-8-sig", newline="") as file:
    rows = list(csv.DictReader(file))
merchants = sorted(row["Merchant"] for row in rows)
total = sum(Decimal(row["Account amount"]) for row in rows)
if merchants != ["Book Shop", "Village Shop"] or total != Decimal("52.50"):
    sys.exit(f"The CSV holds {merchants}, which add up to {total}")
PYTHON
text=$(pdftotext -layout "$tmp/owed.pdf" -) || exit 1
for expected in "Owed to Mia" "Village Shop" "Book Shop" "Total (2 expenses)" "52.50"; do
  grep -qF -- "$expected" <<< "$text" || { echo "The PDF lacks: $expected"; echo "$text"; exit 1; }
done
for other in "Corner Cafe" "Grand Hotel"; do
  if grep -qF -- "$other" <<< "$text"; then echo "The PDF holds $other"; exit 1; fi
done
