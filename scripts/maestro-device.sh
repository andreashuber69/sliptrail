#!/usr/bin/env bash
# Runs the Maestro flows of maestro/ on the one phone or emulator that adb sees (ANDROID_SERIAL picks one of several),
# after installing both APKs of a build on it. The device is assumed pristine: the flows clear the app's data, and the
# app and the OCR helper are uninstalled first, since the build may carry another key than the one installed.
#
# Usage: scripts/maestro-device.sh [--build coverage|release] [--apks DIR] [--no-install] [--explore] [flow.yaml...]
#   --build   coverage (default): the debug build with JaCoCo counters, built as app/build/outputs/apk/coverage and
#             ocr/build/outputs/apk/debug; the counters of every flow are pulled to app/build/coverage.
#             release: app-release.apk and ocr-release.apk, from --apks DIR or the build outputs of both modules.
#   --explore runs maestro/explore/ instead and prints the screen after every step, to find what a flow can tap.
# Results and Maestro's own output go to build/maestro; the exit status is the number of failed flows, at most 125.
# DUMP_UI=failed (default), all or none says after which flows the screen is printed (what a failed flow left).
set -uo pipefail

root=$(cd "$(dirname "$0")/.." && pwd)
build=coverage apks="" install=1 explore=0 flows=()
while [ $# -gt 0 ]; do
  case $1 in
    --build) build=$2; shift 2 ;;
    --apks) apks=$2; shift 2 ;;
    --no-install) install=0; shift ;;
    --explore) explore=1; shift ;;
    -h|--help) sed -n '2,/^set /p' "$0" | sed '$d' | cut -c3-; exit 0 ;;
    *) flows+=("$1"); shift ;;
  esac
done
command -v adb > /dev/null || { echo "adb is not on the PATH"; exit 2; }
command -v maestro > /dev/null || { echo "maestro is not on the PATH (see docs/TESTING.md)"; exit 2; }
[ "$(adb devices | grep -cw device)" -eq 1 ] || [ -n "${ANDROID_SERIAL:-}" ] || { echo "Connect exactly one device, or set ANDROID_SERIAL"; exit 2; }
[ -n "${ANDROID_SERIAL:-}" ] && device=(--device "$ANDROID_SERIAL") || device=()
out=$root/build/maestro
data=$root/maestro/data
dump_ui=${DUMP_UI:-failed}
mkdir -p "$out"

if [ "$build" = coverage ]; then
  app=${apks:-$root/app/build/outputs/apk/coverage}/app-coverage.apk
  ocr=${apks:-$root/ocr/build/outputs/apk/debug}/ocr-debug.apk
else
  app=${apks:-$root/app/build/outputs/apk/release}/app-release.apk
  ocr=${apks:-$root/ocr/build/outputs/apk/release}/ocr-release.apk
fi

if [ "$install" = 1 ]; then
  for apk in "$app" "$ocr"; do [ -f "$apk" ] || { echo "Missing $apk"; exit 2; }; done
  adb uninstall app.sliptrail > /dev/null 2>&1
  adb uninstall app.sliptrail.ocr > /dev/null 2>&1
  adb install "$ocr" > /dev/null && adb install "$app" > /dev/null || { echo "Installing the APKs failed"; exit 2; }
  echo "Installed $(basename "$app") and $(basename "$ocr")"
fi

# What the flows pick from the photo picker and the file picker: a flow's <flow>.pre.sh, which runs before it, puts it on
# the device, after the media of the flow before has been removed.
# Every file is touched after the one before, so that the picker, which lists the newest first, has a known order.
push_media() {
  local dir=$1; shift
  adb shell "mkdir -p $dir"
  for name in "$@"; do
    adb push "$data/$name" "$dir/$name" > /dev/null
    adb shell "touch $dir/$name"
    adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file://$dir/$name" > /dev/null
    sleep 1
  done
}
clear_media() { adb shell "rm -rf /sdcard/Pictures/SlipTrailTest /sdcard/Download/SlipTrailTest"; }
export -f push_media clear_media
export data

# The screen as Maestro's driver sees it (what a failed flow left, or what a step of --explore reached).
print_screen() {
  adb shell uiautomator dump /sdcard/screen.xml > /dev/null 2>&1 &&
    adb exec-out cat /sdcard/screen.xml | python3 "$root/scripts/ui-screen.py" || echo "  (no screen)"
}

# A freshly booted emulator's launcher is often not responding for a while, and Android's dialog for that covers every
# app, so each flow would fail at its first step. Pressing Wait on it is all that is needed.
dismiss_anr() {
  local tap
  tap=$(adb shell uiautomator dump /sdcard/screen.xml > /dev/null 2>&1 &&
    adb exec-out cat /sdcard/screen.xml | python3 "$root/scripts/ui-screen.py" --tap android:id/aerr_wait) || return 1
  echo "Pressing Wait on an app-not-responding dialog"
  adb shell input tap $tap
}

if [ "$explore" = 1 ]; then dump_ui=all; dir=$root/maestro/explore; else dir=$root/maestro/flows; fi
[ ${#flows[@]} -gt 0 ] || flows=("$dir"/*.yaml)
failed=0 results=()
for flow in "${flows[@]}"; do
  name=$(basename "$flow" .yaml)
  echo "::group::$name"
  if [ -x "${flow%.yaml}.pre.sh" ]; then clear_media; "${flow%.yaml}.pre.sh"; fi
  for _ in 1 2 3; do dismiss_anr || break; done
  start=$SECONDS
  maestro "${device[@]}" test --format junit --output "$out/$name.xml" --test-output-dir "$out/$name" "$flow"
  status=$?
  [ $status -eq 0 ] && verdict=passed || { verdict=FAILED; failed=$((failed + 1)); }
  results+=("$(printf '%-8s %-32s %4ss' "$verdict" "$name" $((SECONDS - start)))")
  if [ "$dump_ui" = all ] || { [ "$dump_ui" = failed ] && [ $status -ne 0 ]; }; then echo "Screen after $name:"; print_screen; fi
  [ "$build" = coverage ] && [ "$explore" = 0 ] && { "$root/scripts/coverage-pull.sh" || true; }
  echo "::endgroup::"
done
[ "$build" = coverage ] && [ "$explore" = 1 ] && { "$root/scripts/coverage-pull.sh" || true; }

printf '%s\n' "${results[@]}"
echo "$failed of ${#results[@]} flows failed"
exit $((failed > 125 ? 125 : failed))
