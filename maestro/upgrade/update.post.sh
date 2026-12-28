#!/usr/bin/env bash
# The new pair over the old one, as an update: Android keeps the app's data when the key is the same.
[ -f "${NEW_APK:-}" ] && [ -f "${NEW_OCR_APK:-}" ] || { echo "NEW_APK and NEW_OCR_APK are not the new build's APKs"; exit 1; }
adb install -r "$NEW_OCR_APK" > /dev/null && adb install -r "$NEW_APK" > /dev/null || { echo "Installing the new build over the old one failed"; exit 1; }
run_maestro "$root/maestro/upgrade/update-2.yaml"
