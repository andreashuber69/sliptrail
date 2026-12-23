#!/usr/bin/env bash
# The report of November is German (words, months, amounts like 1.234,50 EUR: the region of the app's language, here English (United States),
# gives the number format only where the language has one of its own, and German has the comma) and the CSV has German headings and the same values
# as ever. Then the app is German and part 2 makes the report of October in English, which reads the German region's way: 1.234,50 EUR.
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
pull() { adb pull "/sdcard/Download/$1" "$tmp" > /dev/null || { echo "No $1"; return 1; }; }
check() { python3 "$root/scripts/check-report.py" "$@"; }
pull Demo-2026-11.pdf && pull Demo-2026-11.zip || exit 1
status=0
check pdf "$tmp/Demo-2026-11.pdf" 2026-11 --language de --decimal-comma || status=1
check csv "$tmp/Demo-2026-11.zip" 2026-11 --language de || status=1

app_locale de-DE
sleep 2
run_maestro "$root/maestro/parts/43-report-language-2.yaml" || exit 1
pull Demo-2026-10.pdf && pull Demo-2026-10.csv || exit 1
check pdf "$tmp/Demo-2026-10.pdf" 2026-10 --decimal-comma || status=1
check csv "$tmp/Demo-2026-10.csv" 2026-10 || status=1
exit $status
