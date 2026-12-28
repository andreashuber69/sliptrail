#!/usr/bin/env bash
# The new pair over the old one, as an update: Android keeps the app's data when the key is the same.
[ -f "${NEW_APK:-}" ] || { echo "NEW_APK is not the new build's app APK"; exit 1; }
# A release run takes upgrade.yml from main, and an older one there names no NEW_OCR_APK: it installs the new helper from the start.
if [ -n "${NEW_OCR_APK:-}" ]; then
  adb install -r "$NEW_OCR_APK" > /dev/null || { echo "Installing the new helper over the old one failed"; exit 1; }
fi
adb install -r "$NEW_APK" > /dev/null || { echo "Installing the new build over the old one failed"; exit 1; }
run_maestro "$root/maestro/upgrade/update-2.yaml"
