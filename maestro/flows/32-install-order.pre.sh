#!/usr/bin/env bash
adb uninstall app.sliptrail > /dev/null
adb uninstall app.sliptrail.ocr > /dev/null
adb install "$app" > /dev/null && adb install "$ocr" > /dev/null
