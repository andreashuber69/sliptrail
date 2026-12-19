#!/usr/bin/env bash
# The picker takes the tenth tap, and the Add button after the refused eleventh, only in a Maestro run of their own: straight after the
# ninth selection the tenth tap opened the picker's preview of the chosen photos, and Add did nothing straight after the eleventh.
# DEBUG: on Android 36 the seventh tap undid the selection; what the picker shows after six photos.
adb shell uiautomator dump /sdcard/screen.xml > /dev/null 2>&1 && adb exec-out cat /sdcard/screen.xml | python3 "$root/scripts/ui-screen.py"
run_maestro "$root/maestro/parts/26-eleven-photos-1b.yaml" || exit 1
run_maestro "$root/maestro/parts/26-eleven-photos-2.yaml" || exit 1
run_maestro "$root/maestro/parts/26-eleven-photos-3.yaml"
