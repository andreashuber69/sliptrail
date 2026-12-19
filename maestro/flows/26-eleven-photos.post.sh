#!/usr/bin/env bash
# DEBUG: what the picker shows right after the eleventh photo was tapped.
run_maestro "$root/maestro/parts/26-eleven-photos-2.yaml" || exit 1
adb shell uiautomator dump /sdcard/screen.xml > /dev/null 2>&1 && adb exec-out cat /sdcard/screen.xml | python3 "$root/scripts/ui-screen.py" | grep -vE "icon_|overlay_|Photo taken"
run_maestro "$root/maestro/parts/26-eleven-photos-3.yaml"
