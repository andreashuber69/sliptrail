#!/usr/bin/env bash
# A share whose file has no content Uri is refused at once, with a toast that no screen dump shows: the app stays where it was and asks nothing.
adb shell am start -n app.sliptrail/.ShareActivity -a android.intent.action.SEND -t image/png \
  --eu android.intent.extra.STREAM file:///sdcard/Pictures/SlipTrailTest/cafe-damaged.png > /dev/null
sleep 5
run_maestro "$root/maestro/parts/42-broken-files-2.yaml"
