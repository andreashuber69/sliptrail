#!/usr/bin/env bash
shot() { adb exec-out screencap | python3 "$root/scripts/screen-light.py"; }
dark=$(shot); echo "Dark mode on: $dark"
night off; sleep 3
light=$(shot); echo "Dark mode off: $light"
[[ $dark == dark* && $light == light* ]]
