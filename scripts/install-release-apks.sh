#!/usr/bin/env bash
# Installs the two signed APKs of a release, a draft included, on the one phone or emulator that adb sees (ANDROID_SERIAL picks one
# of several). scripts/fetch-release-apks.sh downloads them first, into build/release-apks/TAG (the folder of
# `scripts/maestro-device.sh --release TAG`); an earlier install is updated, its data kept. --uninstall removes the app and the OCR
# helper first, which deletes their data, in every profile of the phone; if another profile has them, it asks first. It is needed
# when the installed build carries another key, as a build of your own does.
# Usage: scripts/install-release-apks.sh TAG [--uninstall]
set -euo pipefail

root=$(cd "$(dirname "$0")/.." && pwd)
uninstall=0 args=()
for arg; do if [ "$arg" = --uninstall ]; then uninstall=1; else args+=("$arg"); fi; done
[ ${#args[@]} -eq 1 ] || { sed -n '2,/^set /p' "$0" | sed '$d' | cut -c3-; exit 2; }
tag=${args[0]}
command -v adb > /dev/null || { echo "adb is not on the PATH"; exit 2; }
[ "$(adb devices | grep -cw device)" -eq 1 ] || [ -n "${ANDROID_SERIAL:-}" ] || { echo "Connect exactly one device, or set ANDROID_SERIAL"; exit 2; }

dir=$root/build/release-apks/$tag
"$root/scripts/fetch-release-apks.sh" "$tag" "$dir"
apks=()
for pattern in 'sliptrail-[0-9]*[0-9].apk' 'sliptrail-ocr-[0-9]*[0-9].apk'; do
  files=("$dir"/$pattern)
  [ ${#files[@]} -eq 1 ] && [ -f "${files[0]}" ] || { echo "Expected one $pattern in $dir, found: ${files[*]}"; exit 1; }
  apks+=("${files[0]}")
done

if [ "$uninstall" = 1 ]; then
  "$root/scripts/confirm-uninstall.sh" || exit 1
  adb uninstall app.sliptrail > /dev/null 2>&1 || true
  adb uninstall app.sliptrail.ocr > /dev/null 2>&1 || true
fi
# The helper first, as the flows do; the two can go in either order.
for apk in "${apks[1]}" "${apks[0]}"; do
  result=$(adb install -r "$apk" 2>&1) || { echo "$result"; echo "Installing $(basename "$apk") failed (another key than the installed one? try --uninstall)"; exit 1; }
  echo "Installed $(basename "$apk")"
done
