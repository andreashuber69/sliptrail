#!/usr/bin/env bash
# DEBUG: what the restore says, and whether the backup is a ZIP that Python reads.
adb shell uiautomator dump /sdcard/screen.xml > /dev/null 2>&1 && adb exec-out cat /sdcard/screen.xml | python3 "$root/scripts/ui-screen.py"
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
for name in $(adb shell ls /sdcard/Download | tr -d '\r' | grep '^sliptrail-'); do
  adb pull "/sdcard/Download/$name" "$tmp/$name" > /dev/null
  python3 -I - "$tmp/$name" <<'PY'
import sys, zipfile
z = zipfile.ZipFile(sys.argv[1])
for i in z.infolist():
    print("ZIP", i.filename, "method", i.compress_type, "size", i.file_size, "packed", i.compress_size)
    try:
        z.read(i)
    except Exception as e:
        print("  unreadable:", e)
PY
done
run_maestro "$root/maestro/parts/14-backup-restore-2.yaml"
