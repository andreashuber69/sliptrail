#!/usr/bin/env bash
# The three PDFs are whole and say what the data says, on the paper and inside the margins that were chosen (in points: 0.5 in,
# 0.75 in, 15 mm, 30 mm).
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
for name in Demo-2026 Demo-2026-10 Demo-2026-11-05_2026-11-20; do
  adb pull "/sdcard/Download/$name.pdf" "$tmp" > /dev/null || { echo "No $name.pdf"; exit 1; }
done
check() { python3 "$root/scripts/check-report.py" pdf "$@"; }
status=0
check "$tmp/Demo-2026.pdf" 2026 || status=1
check "$tmp/Demo-2026-10.pdf" 2026-10 --tag Business --paper Letter --margins 36 54 || status=1
check "$tmp/Demo-2026-11-05_2026-11-20.pdf" 2026-11-05..2026-11-20 --paper A4 --margins 42.52 85.04 || status=1
exit $status
