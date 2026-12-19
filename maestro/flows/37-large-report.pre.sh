#!/usr/bin/env bash
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
python3 -I "$root/maestro/data/large_report.py" "$tmp/large-report.zip"
data=$tmp push_media /sdcard/Download/SlipTrailTest large-report.zip
