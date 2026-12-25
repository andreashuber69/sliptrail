#!/usr/bin/env bash
# The report is English whatever the app's language: English words and months, amounts as 1,234.50 EUR, and a CSV with the English headings and the
# same values as ever.
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
pull() { adb pull "/sdcard/Download/$1" "$tmp" > /dev/null || { echo "No $1"; return 1; }; }
check() { python3 "$root/scripts/check-report.py" "$@"; }
pull Demo-2026-11.pdf && pull Demo-2026-11.zip || exit 1
status=0
check pdf "$tmp/Demo-2026-11.pdf" 2026-11 || status=1
check csv "$tmp/Demo-2026-11.zip" 2026-11 || status=1
exit $status
