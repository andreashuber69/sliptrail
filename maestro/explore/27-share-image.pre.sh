#!/usr/bin/env bash
# Shares cafe.png to SlipTrail as another app would: the share target takes content Uris only, so the file is shared through the media store.
push_media /sdcard/Pictures/SlipTrailTest cafe.png
id=$(adb shell content query --uri content://media/external/images/media --projection _id --where "_display_name='cafe.png'" |
  sed -n 's/.*_id=\([0-9]*\).*/\1/p' | head -1)
echo "cafe.png is media $id"
adb shell am start -n app.sliptrail/.ShareActivity -a android.intent.action.SEND -t image/png \
  --eu android.intent.extra.STREAM "content://media/external/images/media/$id" --grant-read-uri-permission
