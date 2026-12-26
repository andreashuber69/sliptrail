#!/usr/bin/env bash
# The language of the app alone, so that the file picker and the save dialog stay in English; the runner clears it after the flow.
app_locale de-DE
sleep 2
run_maestro "$root/maestro/parts/33-german-2.yaml" || exit 1
# The report follows the app's language: its words, its month and its amounts with the decimal comma (1.234,56 EUR) are German, its dates stay
# year-month-day, and it holds what the data holds (scripts/check-report.py).
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
adb pull /sdcard/Download/Demo-2026-11.pdf "$tmp" > /dev/null || { echo "No PDF"; exit 1; }
python3 "$root/scripts/check-report.py" pdf "$tmp/Demo-2026-11.pdf" 2026-11 --language de --decimal-comma || exit 1
# A pristine app that starts in German makes its starter categories in German (clearing the data may take the language with it: it is set again).
adb shell pm clear app.sliptrail > /dev/null || { echo "Cannot clear the app's data"; exit 1; }
app_locale de-DE
sleep 2
run_maestro "$root/maestro/parts/33-german-3.yaml"
