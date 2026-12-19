#!/usr/bin/env bash
# The phone gets a PIN, which App lock needs.
adb shell locksettings set-pin 1234
adb shell locksettings get-disabled
adb shell dumpsys fingerprint | head -5
