#!/usr/bin/env bash
# Installs the APKs of a release, a draft included, on the one phone or emulator that adb sees (ANDROID_SERIAL picks one of several):
# the coverage pair of the full test run or the signed release pair. scripts/fetch-release-apks.sh downloads them first, into
# build/release-apks/TAG (the folder of `scripts/maestro-device.sh --release TAG`); an earlier install is updated, its data kept.
# --uninstall removes the app and the OCR helper first, which deletes their data (and the coverage counters: pull them first with
# scripts/coverage-pull.sh), in every profile of the phone; if another profile has them, it asks first. It is needed when the installed build carries another key, as the coverage build does against the release.
# With the coverage build it also deletes app/build/coverage, the counters pulled so far, so that a new test session starts with none;
# with the release build it leaves them, since they may not have been sent yet (the smoke tests on the release APKs do not count).
# Usage: scripts/install-release-apks.sh TAG coverage|release [--uninstall]
set -euo pipefail

root=$(cd "$(dirname "$0")/.." && pwd)
uninstall=0 args=()
for arg; do if [ "$arg" = --uninstall ]; then uninstall=1; else args+=("$arg"); fi; done
[ ${#args[@]} -eq 2 ] || { sed -n '2,/^set /p' "$0" | sed '$d' | cut -c3-; exit 2; }
tag=${args[0]} build=${args[1]}
case $build in
  coverage) patterns=('sliptrail-[0-9]*-coverage.apk' 'sliptrail-ocr-[0-9]*-debug.apk') ;;
  release) patterns=('sliptrail-[0-9]*[0-9].apk' 'sliptrail-ocr-[0-9]*[0-9].apk') ;;
  *) echo "Unknown build $build (coverage or release)"; exit 2 ;;
esac
command -v adb > /dev/null || { echo "adb is not on the PATH"; exit 2; }
[ "$(adb devices | grep -cw device)" -eq 1 ] || [ -n "${ANDROID_SERIAL:-}" ] || { echo "Connect exactly one device, or set ANDROID_SERIAL"; exit 2; }

dir=$root/build/release-apks/$tag
"$root/scripts/fetch-release-apks.sh" "$tag" "$build" "$dir"
apks=()
for pattern in "${patterns[@]}"; do
  files=("$dir"/$pattern)
  [ ${#files[@]} -eq 1 ] && [ -f "${files[0]}" ] || { echo "Expected one $pattern in $dir, found: ${files[*]}"; exit 1; }
  apks+=("${files[0]}")
done

if [ "$uninstall" = 1 ]; then
  "$root/scripts/confirm-uninstall.sh" || exit 1
  adb uninstall app.sliptrail > /dev/null 2>&1 || true
  adb uninstall app.sliptrail.ocr > /dev/null 2>&1 || true
  if [ "$build" = coverage ] && [ -d "$root/app/build/coverage" ]; then rm -r "$root/app/build/coverage"; echo "Deleted app/build/coverage"; fi
fi
# The helper first, as the flows do; the two can go in either order.
for apk in "${apks[1]}" "${apks[0]}"; do
  result=$(adb install -r "$apk" 2>&1) || { echo "$result"; echo "Installing $(basename "$apk") failed (another key than the installed one? try --uninstall)"; exit 1; }
  echo "Installed $(basename "$apk")"
done
