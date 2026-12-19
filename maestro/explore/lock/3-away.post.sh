#!/usr/bin/env bash
sleep 65
adb shell monkey -p app.sliptrail -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1
sleep 3
