#!/usr/bin/env bash
echo "Screenshot with the block off: $(adb exec-out screencap | python3 "$root/scripts/screen-black.py")"
