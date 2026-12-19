#!/usr/bin/env bash
# The CSV files and the ZIP say what the data says (scripts/check-report.py).
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
for name in Demo-2026-11.csv Demo-2026-10.csv Demo-2026-11.zip; do
  adb pull "/sdcard/Download/$name" "$tmp" > /dev/null || { echo "No $name"; exit 1; }
done
check() { python3 "$root/scripts/check-report.py" csv "$@"; }
status=0
check "$tmp/Demo-2026-11.csv" 2026-11 || status=1
check "$tmp/Demo-2026-10.csv" 2026-10 --semicolon || status=1
check "$tmp/Demo-2026-11.zip" 2026-11 || status=1
exit $status
