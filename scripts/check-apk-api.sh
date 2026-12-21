#!/usr/bin/env bash
# Fails if the code of an APK calls a method that Android has only from 35 on, and the app runs from 33: the list methods of
# JDK 21's sequenced collections. Kotlin on JDK 21 binds list.removeLast() and list.reversed() to them instead of to its own
# functions, and the call throws NoSuchMethodError on an older phone, where no unit test on the JVM can show it.
# Usage: scripts/check-apk-api.sh app/build/outputs/apk/release/<apk>
set -euo pipefail

apk=$1
tools=$(ls -d "${ANDROID_HOME:-$HOME/android-sdk}"/build-tools/* | sort -V | tail -1)
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

unzip -q "$apk" 'classes*.dex' -d "$tmp"
for dex in "$tmp"/classes*.dex; do "$tools/dexdump" -d "$dex"; done |
  awk '
    /\|\[[0-9a-f]+\] / { caller = $0; sub(/^.*\|\[[0-9a-f]+\] /, "", caller) }
    /invoke-.* Ljava\/util\/(List|ArrayList|Vector|Stack|AbstractList|CopyOnWriteArrayList|LinkedHashSet|LinkedHashMap|SortedSet);\.(reversed|getFirst|getLast|removeFirst|removeLast|addFirst|addLast):/ {
      callee = $0; sub(/^.*, /, "", callee); sub(/ \/\/.*$/, "", callee); print caller " calls " callee
    }' | sort -u > "$tmp/calls.txt"
if [ -s "$tmp/calls.txt" ]; then
  echo "Calls of methods that Android has only from 35 on:"
  cat "$tmp/calls.txt"
  exit 1
fi
