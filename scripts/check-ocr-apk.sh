#!/usr/bin/env bash
# Fails if R8 removed the constructor of an ML Kit component registrar in the OCR helper's APK. ML Kit creates
# the registrars named in the manifest by reflection; without them no text recognizer exists and every scan fails
# on the phone, which no unit test can show. Usage: scripts/check-ocr-apk.sh ocr/build/outputs/apk/release/<apk>
set -euo pipefail

apk=$1
tools=$(ls -d "${ANDROID_HOME:-$HOME/android-sdk}"/build-tools/* | sort -V | tail -1)
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

unzip -q "$apk" 'classes*.dex' -d "$tmp"
for dex in "$tmp"/classes*.dex; do "$tools/dexdump" "$dex"; done > "$tmp/classes.txt"
registrars=$("$tools/aapt2" dump xmltree --file AndroidManifest.xml "$apk" |
  { grep -o 'com\.google\.firebase\.components:[A-Za-z0-9_.$]*' || true; } | cut -d: -f2 | sort -u)
test -n "$registrars" || { echo "No component registrars in the manifest of $apk"; exit 1; }

for class in $registrars; do
  descriptor="Class descriptor  : 'L${class//./\/};'"
  awk -v d="$descriptor" '
    /Class descriptor  :/ { in_class = (index($0, d) > 0); found = found || in_class }
    in_class && /name +: .<init>./ { ok = 1 }
    END { exit !(found && ok) }' "$tmp/classes.txt" || { echo "R8 removed the constructor of $class"; failed=1; }
done
exit "${failed:-0}"
