#!/usr/bin/env bash
# The phone loses its PIN while the app is in the background.
adb shell input keyevent KEYCODE_HOME
adb shell locksettings clear --old 1234
adb shell monkey -p app.sliptrail -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1
sleep 3
