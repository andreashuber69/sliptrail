#!/usr/bin/env bash
# DEBUG: what the picker shows after nine photos, then the tenth and the rest.
adb shell uiautomator dump /sdcard/screen.xml > /dev/null 2>&1 && adb exec-out cat /sdcard/screen.xml | python3 "$root/scripts/ui-screen.py"
run_maestro "$root/maestro/parts/26-eleven-photos-2.yaml"
