#!/usr/bin/env bash
sleep 65 # the app locks after more than a minute away
adb shell am kill app.sliptrail # what Android does to an app in the background that it needs the memory of
run_maestro "$root/maestro/parts/40-lock-restart-2.yaml"
