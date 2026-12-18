#!/usr/bin/env bash
# The report is a PDF, a ZIP and a CSV, and each holds the expense.
dir=/sdcard/Download
[ "$(adb shell "head -c 5 $dir/Household-*.pdf")" = "%PDF-" ] || { echo "No PDF"; exit 1; }
adb shell "tail -c 32 $dir/Household-*.pdf" | grep -aq '%%EOF' || { echo "The PDF is cut off"; exit 1; }
[ "$(adb shell "head -c 2 $dir/Household-*.zip")" = "PK" ] || { echo "No ZIP"; exit 1; }
adb shell "cat $dir/Household-*.csv" | grep -aq 'Corner Cafe' || { echo "The CSV lacks the merchant"; exit 1; }
adb shell "cat $dir/Household-*.csv" | grep -aq '12.50' || { echo "The CSV lacks the amount"; exit 1; }
