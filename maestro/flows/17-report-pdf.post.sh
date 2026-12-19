#!/usr/bin/env bash
# The PDF is whole and says what the data says (scripts/check-report.py).
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
adb pull /sdcard/Download/Demo-2026-11.pdf "$tmp" > /dev/null || { echo "No PDF"; exit 1; }
python3 "$root/scripts/check-report.py" pdf "$tmp/Demo-2026-11.pdf" 2026-11
