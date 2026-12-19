#!/usr/bin/env bash
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
python3 -I "$root/maestro/data/large_report.py" "$tmp/large-report.zip"
adb shell mkdir -p /sdcard/Download/SlipTrailTest
adb push "$tmp/large-report.zip" /sdcard/Download/SlipTrailTest/large-report.zip > /dev/null
