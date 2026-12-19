#!/usr/bin/env bash
# The new build over the old one, as an update: Android keeps the app's data when the key is the same.
[ -f "${NEW_APK:-}" ] || { echo "NEW_APK is not the new build's app APK"; exit 1; }
adb install -r "$NEW_APK" > /dev/null || { echo "Installing the new build over the old one failed"; exit 1; }
run_maestro "$root/maestro/upgrade/update-2.yaml"
