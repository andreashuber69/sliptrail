#!/usr/bin/env bash
# The one file is the short report, a clean PDF without the tail of the long one (scripts/check-report.py counts the %%EOF).
[ "$(adb shell "ls /sdcard/Download/Demo-* | wc -l" | tr -d '\r')" = 1 ] || { echo "Not one report: the dialog made a copy instead of overwriting, or the save did not end"; adb shell "ls -l /sdcard/Download/Demo-*"; exit 1; }
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
adb pull /sdcard/Download/Demo-2026-11.pdf "$tmp" > /dev/null || { echo "No PDF"; exit 1; }
python3 "$root/scripts/check-report.py" pdf "$tmp/Demo-2026-11.pdf" 2026-11 --no-photos
