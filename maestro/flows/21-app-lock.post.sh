#!/usr/bin/env bash
sleep 65 # the app locks after more than a minute away
run_maestro "$root/maestro/parts/21-app-lock-2.yaml" || exit 1
adb shell input keyevent KEYCODE_HOME
release_pin
run_maestro "$root/maestro/parts/21-app-lock-3.yaml"
