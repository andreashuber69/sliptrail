#!/usr/bin/env bash
# The PDF with text is read without the helper only where the phone gives a text layer: Android 15 (API 35) and later.
if [ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" -ge 35 ]; then
  run_maestro "$root/maestro/parts/28-remove-helper-pdf.yaml" || exit 1
fi
adb install "$ocr" > /dev/null || { echo "Installing the helper again failed"; exit 1; }
run_maestro "$root/maestro/parts/28-remove-helper-2.yaml"
