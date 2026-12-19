#!/usr/bin/env bash
echo "Screenshot with the block on: $(adb exec-out screencap | python3 "$root/scripts/screen-black.py")"
