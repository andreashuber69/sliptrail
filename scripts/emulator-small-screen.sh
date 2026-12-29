#!/usr/bin/env bash
# Gives the emulator that adb sees the screen of a small phone, 360 x 780 dp with three navigation buttons, and boots it again.
# The launcher has to start with that screen: changed on a running emulator, its taskbar is at times twice as tall for a while
# and takes the taps on what lies above the navigation bar. maestro.yml runs it before the flows of the coverage build.
set -euo pipefail
[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1 ] || { echo "Only for an emulator"; exit 2; }
adb shell wm size 1080x2340
adb shell wm density 480
adb shell cmd overlay enable com.android.internal.systemui.navbar.threebutton
sleep 2 # the overlay is saved a moment later
adb reboot
adb wait-for-disconnect
adb wait-for-device
until [ "$(adb shell getprop sys.boot_completed 2> /dev/null | tr -d '\r')" = 1 ]; do sleep 2; done
adb shell input keyevent 82 # unlock
