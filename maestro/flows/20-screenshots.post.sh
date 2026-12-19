#!/usr/bin/env bash
# The screenshot is black (or, on Android 13, refused) while the block is on, and shows the app after it was switched off.
black() { adb exec-out screencap | python3 "$root/scripts/screen-black.py"; }
shot=$(black); echo "Block on, after a restart: $shot"
[[ $shot == black* || $shot == refused* ]] || { echo "The screenshot should be black"; exit 1; }
run_maestro "$root/maestro/parts/20-screenshots-off.yaml" || exit 1
shot=$(black); echo "Block off: $shot"
[[ $shot == "shows the app"* ]] || { echo "The screenshot should show the app"; exit 1; }
