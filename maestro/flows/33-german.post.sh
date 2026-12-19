#!/usr/bin/env bash
# The language of the app alone, so that the file picker and the save dialog stay in English; the runner clears it after the flow.
app_locale de-DE
sleep 2
run_maestro "$root/maestro/parts/33-german-2.yaml" || exit 1
# The PDF has the German decimal comma and thousands point, and no English amount; its dates are day.month.year.
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
adb pull /sdcard/Download/Demo-2026-11.pdf "$tmp" > /dev/null || { echo "No PDF"; exit 1; }
text=$(pdftotext -layout "$tmp/Demo-2026-11.pdf" -)
grep -qE '[0-9]\.[0-9]{3},[0-9]{2} EUR' <<< "$text" || { echo "No amount like 1.234,56 EUR in the PDF"; exit 1; }
! grep -qE '[0-9]\.[0-9]{2} EUR' <<< "$text" || { echo "An amount like 12.50 EUR in the PDF"; exit 1; }
grep -qE '[0-9]{2}\.[0-9]{2}\.[0-9]{4}' <<< "$text" || { echo "No date like 05.11.2026 in the PDF"; exit 1; }
