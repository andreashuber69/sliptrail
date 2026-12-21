#!/usr/bin/env bash
# A share whose file has no content Uri is refused at once, with a toast that lasts a few seconds: look for it until it shows.
adb shell am start -n app.sliptrail/.ShareActivity -a android.intent.action.SEND -t image/png \
  --eu android.intent.extra.STREAM file:///sdcard/Pictures/SlipTrailTest/cafe-damaged.png > /dev/null
for _ in $(seq 8); do
  adb shell uiautomator dump /sdcard/toast.xml > /dev/null 2>&1 &&
    adb exec-out cat /sdcard/toast.xml | grep -q "SlipTrail could not read what was shared" && exit 0
done
echo "The toast \"SlipTrail could not read what was shared\" did not show"
exit 1
