#!/usr/bin/env bash
adb install "$ocr" > /dev/null || { echo "Installing the helper again failed"; exit 1; }
run_maestro "$root/maestro/parts/28-remove-helper-2.yaml"
