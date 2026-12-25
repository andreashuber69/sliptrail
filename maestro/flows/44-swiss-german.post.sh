#!/usr/bin/env bash
# The report follows the app's language, Deutsch (Schweiz): German words and months, amounts as Android writes them for de-CH (1’234.50 EUR), and the CSV
# (a ZIP, since the photos are on) has the German headings and the same values as ever.
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
pull() { adb pull "/sdcard/Download/$1" "$tmp" > /dev/null || { echo "No $1"; return 1; }; }
check() { python3 "$root/scripts/check-report.py" "$@"; }
pull Demo-2026-11.pdf && pull Demo-2026-11.zip || exit 1
status=0
check pdf "$tmp/Demo-2026-11.pdf" 2026-11 --language de --swiss || status=1
check csv "$tmp/Demo-2026-11.zip" 2026-11 --language de || status=1
exit $status
