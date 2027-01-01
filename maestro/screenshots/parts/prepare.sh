#!/usr/bin/env bash
# What every walk starts with, called by its .pre.sh: the run's language and font size (screenshots.sh sets SHOTS_LOCALE and
# SHOTS_FONT_SCALE), dark mode, no network, so that the exchange rates that are to be pending stay so, and the backup to restore.
# The runner puts the settings back after the walk.
set -e
# The app as new. It is cleared here and not at the launch, since clearing its data takes its language away as well.
adb shell pm clear app.sliptrail > /dev/null
put_setting system font_scale "$SHOTS_FONT_SCALE"
app_locale "$SHOTS_LOCALE"
night on
airplane on
data=$root/build/screenshots push_media /sdcard/Download/SlipTrailTest screenshots.zip
