#!/usr/bin/env bash
# Runs the Maestro flows of maestro/ on the one phone or emulator that adb sees (ANDROID_SERIAL picks one of several),
# after installing both APKs of a build on it. The device is assumed pristine: the flows clear the app's data, and the
# app and the OCR helper are uninstalled first, since the build may carry another key than the one installed. A phone has to
# have its main profile in front; before SlipTrail is removed from other profiles too, the script asks (confirm-uninstall.sh).
#
# Without --apks, --release and --no-install the APKs of the checkout are installed, after Gradle has brought them up to date
# (it builds only what changed), for the ABI of the device. A release build is signed with KEYSTORE_FILE and the variables
# that go with it (README.md), or without them with a throwaway key in build/.
#
# Usage: scripts/maestro-device.sh [--build coverage|release] [--apks DIR | --release TAG] [--shard I/N] [--no-install] [--explore] [flow.yaml...]
#   --build   coverage (default): the debug build with JaCoCo counters, built as app/build/outputs/apk/coverage and
#             ocr/build/outputs/apk/debug; the counters of every flow are pulled to app/build/coverage.
#             release: the signed APKs of the app and of the helper (sliptrail-<version>.apk and sliptrail-ocr-<version>.apk, or
#             app-release.apk and ocr-release.apk of an older build), from --apks DIR or the build outputs of both modules.
#   --release downloads the signed APKs of the release TAG (a draft too) with gh, into build/release-apks/TAG, and installs
#             those, as --build release: scripts/fetch-release-apks.sh. Files that are there already are kept.
#   --shard   runs the Ith of N shares of the flows, so that N emulators share them (CI does this); the flows do not depend on each
#             other, and maestro/durations.txt lets the shares take about the same time. Flows named on the command line are shared out too.
#   --explore runs maestro/explore/ instead and prints the screen after every step, to find what a flow can tap.
# Results and Maestro's own output go to build/maestro; the exit status is the number of failed flows, at most 125.
# DUMP_UI=failed (default), all or none says after which flows the screen is printed (what a failed flow left).
# The animation scales are 0 and "Stay awake" is on during the run, as before afterwards; maestro is found in ~/.maestro/bin without a PATH entry.
# A flow that fails with the launcher or Android's not-responding dialog on screen instead of the app did not get to run,
# which a slow emulator causes, or while the phone's USB connection dropped for a moment: it is run again, up to three times in all.
set -uo pipefail

root=$(cd "$(dirname "$0")/.." && pwd)
build=coverage apks="" release="" shard="" install=1 explore=0 flows=()
while [ $# -gt 0 ]; do
  case $1 in
    --build) build=$2; shift 2 ;;
    --apks) apks=$2; shift 2 ;;
    --release) release=$2; shift 2 ;;
    --shard) shard=$2; shift 2 ;;
    --no-install) install=0; shift ;;
    --explore) explore=1; shift ;;
    -h|--help) sed -n '2,/^set /p' "$0" | sed '$d' | cut -c3-; exit 0 ;;
    -*) echo "Unknown option $1 (see --help)"; exit 2 ;;
    *) flows+=("$1"); shift ;;
  esac
done
PATH=$PATH:$HOME/.maestro/bin # where Maestro's installer puts it
export MAESTRO_DISABLE_UPDATE_CHECK=true # the version is the one that CI uses (docs/TESTING.md)
command -v adb > /dev/null || { echo "adb is not on the PATH"; exit 2; }
command -v maestro > /dev/null || { echo "maestro was not found (see Part 3 of docs/TESTING.md)"; exit 2; }
[ "$(adb devices | grep -cw device)" -eq 1 ] || [ -n "${ANDROID_SERIAL:-}" ] || { echo "Connect exactly one device, or set ANDROID_SERIAL"; exit 2; }
user=$(adb shell am get-current-user | tr -d '\r')
[ "$user" = 0 ] || { echo "Profile $user is in front: switch the phone to its main profile, which the flows and the script's adb commands act on"; exit 2; }
out=$root/build/maestro
data=$root/maestro/data
dump_ui=${DUMP_UI:-failed}
mkdir -p "$out"

if [ -n "$release" ]; then
  build=release apks=$root/build/release-apks/$release
  "$root/scripts/fetch-release-apks.sh" "$release" "$apks" || exit 2
fi
[ -z "$apks" ] || apks=$(cd "$apks" && pwd) || { echo "No folder $apks"; exit 2; }
# The checkout's own APKs, brought up to date before the phone is touched. An unsigned APK cannot be installed, and any key
# does for a release build here, since both apps are uninstalled first.
if [ "$install" = 1 ] && [ -z "$apks" ]; then
  (
    cd "$root" || exit
    abi=$(adb shell getprop ro.product.cpu.abi | tr -d '\r')
    if [ "$build" = coverage ]; then
      tasks=(:app:assembleCoverage :ocr:assembleDebug)
    else
      tasks=(:app:assembleRelease :ocr:assembleRelease)
      [ -n "${KEYSTORE_FILE:-}" ] || { mkdir -p build && RUNNER_TEMP=$root/build . scripts/test-key.sh; } || exit
    fi
    ./gradlew "${tasks[@]}" -Pabi="$abi"
  ) || { echo "Building the APKs failed"; exit 2; }
fi
# The first file of a folder that matches one of the patterns: the APKs are named after their version, those of older builds after their module.
find_apk() {
  local dir=$1 pattern file; shift
  for pattern; do
    for file in "$dir"/$pattern; do [ -f "$file" ] && { echo "$file"; return; }; done
  done
  echo "$dir/$1"
}
if [ "$build" = coverage ]; then
  app=$(find_apk "${apks:-$root/app/build/outputs/apk/coverage}" 'sliptrail-[0-9]*-coverage.apk' app-coverage.apk)
  ocr=$(find_apk "${apks:-$root/ocr/build/outputs/apk/debug}" 'sliptrail-ocr-[0-9]*-debug.apk' ocr-debug.apk)
else
  app=$(find_apk "${apks:-$root/app/build/outputs/apk/release}" 'sliptrail-[0-9]*[0-9].apk' app-release.apk)
  ocr=$(find_apk "${apks:-$root/ocr/build/outputs/apk/release}" 'sliptrail-ocr-[0-9]*[0-9].apk' ocr-release.apk)
fi

if [ "$install" = 1 ]; then
  for apk in "$app" "$ocr"; do [ -f "$apk" ] || { echo "Missing $apk"; exit 2; }; done
  "$root/scripts/confirm-uninstall.sh" || exit 2
  adb uninstall app.sliptrail > /dev/null 2>&1
  adb uninstall app.sliptrail.ocr > /dev/null 2>&1
  adb install "$ocr" > /dev/null && adb install "$app" > /dev/null || { echo "Installing the APKs failed"; exit 2; }
  echo "Installed $(basename "$app") and $(basename "$ocr")"
fi

# What the flows pick from the photo picker and the file picker: a flow's <flow>.pre.sh, which runs before it, puts it on
# the device, after the files of the flow before have been removed. A <flow>.post.sh runs after a flow that passed and
# checks what it left on the device; its failure fails the flow. Both are bash scripts that can use the functions below.
# Every file is touched after the one before, so that the picker, which lists the newest first, has a known order.
push_media() {
  local dir=$1; shift
  adb shell "mkdir -p $dir"
  for name in "$@"; do
    local from=${name%%:*} to=${name##*:} # a copy under another name is source:target
    adb push "$data/$from" "$dir/$to" > /dev/null
    adb shell "touch $dir/$to"
    adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file://$dir/$to" > /dev/null
    sleep 1
  done
}
# The files that the flows leave: what they push, and what the app saves (reports of the accounts that the flows name, backups).
clear_media() {
  adb shell "rm -rf /sdcard/Pictures/SlipTrailTest /sdcard/Download/SlipTrailTest /sdcard/Download/Household-* /sdcard/Download/Demo-* /sdcard/Download/Probe-* /sdcard/Download/Work-* /sdcard/Download/sliptrail-*"
}
# Shares an image or a PDF of maestro/data to the app, as another app's Share menu does. The share target takes content Uris only,
# so the file goes through the media store (a PDF into Downloads, where the store takes it). send_share is the share itself;
# share_image first starts the app with an account, since a share needs one.
send_share() {
  local dir=/sdcard/Pictures/SlipTrailTest type=image/png collection=content://media/external/images/media
  case $1 in *.pdf) dir=/sdcard/Download/SlipTrailTest type=application/pdf collection=content://media/external/file ;; esac
  push_media $dir "$1"
  local id
  id=$(adb shell content query --uri $collection --projection _id:_display_name | tr -d '\r' |
    sed -n "s/.*_id=\([0-9]*\), _display_name=$1\$/\1/p" | head -1)
  [ -n "$id" ] || { echo "$1 is not in the media store"; return 1; }
  # `am start` cannot set the clip data that makes Android grant access to the shared file, but it grants the data Uri.
  adb shell am start -n app.sliptrail/.ShareActivity -a android.intent.action.SEND -t $type \
    -d "$collection/$id" --eu android.intent.extra.STREAM "$collection/$id" \
    --grant-read-uri-permission
}
share_image() {
  run_maestro "$root/maestro/setup/household.yaml" || return 1
  send_share "$1"
}
# --no-ansi: one line per step or result instead of a display that a terminal redraws, which fills a copied log with fragments.
run_maestro() { maestro ${ANDROID_SERIAL:+--device "$ANDROID_SERIAL"} test --no-ansi "$@"; }
# The app lock needs a screen lock: set_pin gives the phone the PIN 1234, and the runner takes it away after the flow, whatever
# became of the flow. A phone that has a screen lock already is refused, so that the runner never removes one that is not its own.
pin_file=$out/pin-set
set_pin() {
  release_pin
  adb shell locksettings set-pin 1234 | grep -q "Pin set" || { echo "The phone has a screen lock already: remove it first (docs/TESTING.md, Part 3)"; return 1; }
  touch "$pin_file"
}
release_pin() {
  [ -f "$pin_file" ] || return 0
  adb shell locksettings clear --old 1234 > /dev/null 2>&1
  rm -f "$pin_file"
}
# Settings that a flow changes (rotation, the clock, airplane mode, the app's language): put_setting <namespace> <key> <value> remembers the value
# before the first change, and the runner puts every remembered value back after each flow attempt and at the end.
settings_file=$out/settings-saved
put_setting() {
  grep -q "^$1 $2 " "$settings_file" 2> /dev/null || echo "$1 $2 $(adb shell settings get "$1" "$2" | tr -d '\r')" >> "$settings_file"
  adb shell settings put "$1" "$2" "$3"
}
# Airplane mode needs the switch of connectivity, not only the setting: airplane on|off.
airplane() {
  grep -q "^global airplane_mode_on " "$settings_file" 2> /dev/null || echo "global airplane_mode_on $(adb shell settings get global airplane_mode_on | tr -d '\r')" >> "$settings_file"
  adb shell cmd connectivity airplane-mode "$([ "$1" = on ] && echo enable || echo disable)"
}
# The language of the app alone (Android 13 and later), so that Android's own pickers stay as they are: app_locale de-DE. The runner clears it
# after every flow attempt, whoever set it (flow 9 chooses a language in Settings), so that no flow starts in a language left by another.
app_locale() { adb shell cmd locale set-app-locales app.sliptrail --locales "$1"; }
# Dark mode: night on|off. The runner puts it back as it was (yes, no or auto).
night() {
  grep -q "^uimode night " "$settings_file" 2> /dev/null || echo "uimode night $(adb shell cmd uimode night | tr -d '\r' | sed 's/.*: //')" >> "$settings_file"
  adb shell cmd uimode night "$([ "$1" = on ] && echo yes || echo no)"
}
restore_settings() {
  adb shell cmd locale set-app-locales app.sliptrail < /dev/null > /dev/null 2>&1
  [ -f "$settings_file" ] || return 0
  while read -r namespace key value; do
    # adb reads the standard input, which here is the list.
    if [ "$key" = night ]; then adb shell cmd uimode night "$value" < /dev/null
    elif [ "$key" = airplane_mode_on ]; then adb shell cmd connectivity airplane-mode "$([ "$value" = 1 ] && echo enable || echo disable)" < /dev/null
    elif [ "$value" = null ]; then adb shell settings delete "$namespace" "$key" < /dev/null > /dev/null
    else adb shell settings put "$namespace" "$key" "$value" < /dev/null; fi
  done < "$settings_file"
  rm -f "$settings_file"
}
export -f push_media clear_media send_share share_image run_maestro set_pin release_pin put_setting airplane app_locale night restore_settings
export data root pin_file settings_file app ocr

# The screen as Maestro's driver sees it (what a failed flow left, or what a step of --explore reached); the XML stays in
# $out/screen.xml.
print_screen() {
  rm -f "$out/screen.xml"
  adb shell uiautomator dump /sdcard/screen.xml > /dev/null 2>&1 && adb exec-out cat /sdcard/screen.xml > "$out/screen.xml" &&
    python3 "$root/scripts/ui-screen.py" < "$out/screen.xml" || echo "  (no screen)"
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

# Whether the screen of a failed flow shows the launcher, that dialog or the notification shade instead of the app: the flow did
# not get to run, because a slow emulator lost the app or the launcher stopped responding, or something pulled down the shade.
lost_the_app() { grep -qE 'aerr_wait|nexuslauncher|notification_stack_scroller' "$out/screen.xml" 2> /dev/null; }

# No dialog for an app that crashes or does not respond: the flow's failure says enough, and the dialog hides the screen.
[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1 ] && adb shell settings put global hide_error_dialogs 1

# Animations make Maestro wait and its taps miss, and a screen that goes dark fails every flow: during the run the animation scales are 0
# and "Stay awake" of the developer options is on (the screen stays on while the phone is plugged in); afterwards they are as they were.
changes=(window_animation_scale=0 transition_animation_scale=0 animator_duration_scale=0 stay_on_while_plugged_in=7) saved=()
for change in "${changes[@]}"; do
  saved+=("$(adb shell settings get global "${change%=*}" | tr -d '\r')")
  adb shell settings put global "${change%=*}" "${change#*=}"
done
restore_globals() {
  for i in "${!changes[@]}"; do
    key=${changes[$i]%=*}
    if [ "${saved[$i]}" = null ]; then adb shell settings delete global "$key" > /dev/null
    else adb shell settings put global "$key" "${saved[$i]}"; fi
  done
}
# Flow 28 removes the OCR helper and installs it again; if it fails in between, the flows after it still need the helper.
ensure_helper() { adb shell pm path app.sliptrail.ocr < /dev/null | grep -q package || { [ ! -f "$ocr" ] || adb install "$ocr" > /dev/null; }; }
cleanup() { restore_globals; release_pin; restore_settings; ensure_helper; }
trap cleanup EXIT

# A phone's USB connection can drop for a few seconds and come back, which fails the flow that is running. adb numbers every
# connection, so a changed number after a failed flow says that the connection dropped; the flow is then run again.
transport_id() {
  adb devices -l | awk -v serial="${ANDROID_SERIAL:-}" \
    'NR > 1 && $2 == "device" && (serial == "" || $1 == serial) { for (i = 1; i <= NF; i++) if ($i ~ /^transport_id:/) { print $i; exit } }'
}
wait_for_device() { for _ in $(seq 30); do [ "$(adb get-state 2> /dev/null)" = device ] && return 0; sleep 2; done; return 1; }

if [ "$explore" = 1 ]; then dump_ui=all; dir=$root/maestro/explore; else dir=$root/maestro/flows; fi
# A pre or post script without the executable bit would be skipped without a word.
notexec=$(find "$dir" -name '*.sh' ! -perm -u+x)
[ -z "$notexec" ] || { echo "Not executable: $notexec"; exit 2; }
[ ${#flows[@]} -gt 0 ] || flows=("$dir"/*.yaml)
if [ -n "$shard" ]; then
  [[ $shard =~ ^([1-9][0-9]*)/([1-9][0-9]*)$ ]] && [ "${BASH_REMATCH[1]}" -le "${BASH_REMATCH[2]}" ] || { echo "--shard takes I/N, with I from 1 to N"; exit 2; }
  index=${BASH_REMATCH[1]} count=${BASH_REMATCH[2]} kept=() load=()
  for ((i = 0; i < count; i++)); do load+=(0); done
  # Longest first, each flow to the shard with the least time so far (maestro/durations.txt; 100 seconds for a flow that is not in it).
  # Every shard computes the same deal, so each flow runs once.
  while read -r seconds flow; do
    least=0
    for ((i = 1; i < count; i++)); do [ "${load[i]}" -lt "${load[least]}" ] && least=$i; done
    load[least]=$((load[least] + seconds))
    [ "$least" -eq $((index - 1)) ] && kept+=("$flow")
  done < <(for flow in "${flows[@]}"; do
    echo "$(awk -v name="$(basename "$flow" .yaml)" 'BEGIN { seconds = 100 } $1 == name { seconds = $2 } END { print seconds }' "$root/maestro/durations.txt") $flow"
  done | sort -k1,1nr -k2,2)
  flows=($(printf '%s\n' ${kept[@]+"${kept[@]}"} | sort))
fi
failed=0 results=()
for flow in "${flows[@]}"; do
  name=$(basename "$flow" .yaml)
  wait_for_device
  if [ "$(adb get-state 2> /dev/null)" != device ]; then
    echo "The device is gone: $name and the flows after it were not run"
    results+=("$(printf '%-8s %-32s' "NOT RUN" "$name")"); failed=$((failed + 1)); continue
  fi
  echo "::group::$name"
  for attempt in 1 2 3; do
    # A probe goes on where the one before it stopped, so only a probe that pushes files clears them first.
    if [ "$explore" = 0 ] || [ -x "${flow%.yaml}.pre.sh" ]; then clear_media; fi
    for _ in 1 2 3; do dismiss_anr || break; done
    if [ -x "${flow%.yaml}.pre.sh" ] && ! "${flow%.yaml}.pre.sh"; then
      echo "Preparing $name failed"
      [ $attempt -lt 3 ] && continue
    fi
    for _ in 1 2 3; do dismiss_anr || break; done
    # An open notification shade covers the app.
    adb shell cmd statusbar collapse
    start=$SECONDS
    adb logcat -b all -c
    connection=$(transport_id)
    run_maestro --format junit --output "$out/$name.xml" --test-output-dir "$out/$name" --debug-output "$out/$name/debug" --flatten-debug-output "$flow"
    status=$?
    dropped=0
    if [ $status -ne 0 ] && wait_for_device && [ "$(transport_id)" != "$connection" ]; then
      dropped=1
      echo "The device dropped out. What the phone's log says about USB:"
      adb logcat -b all -d | grep -iE "UsbDeviceManager|UsbPortManager|UsbHostManager|adbd|usb" | tail -30 | cut -c1-220
    fi
    if [ $status -eq 0 ] && [ -x "${flow%.yaml}.post.sh" ]; then
      "${flow%.yaml}.post.sh" || { echo "Checking what $name left on the device failed"; status=1; }
    fi
    # The screen first: putting the settings back takes the app's language away and the PIN, which changes what the app shows.
    if [ "$dump_ui" = all ] || { [ "$dump_ui" = failed ] && [ $status -ne 0 ]; }; then echo "Screen after $name:"; print_screen; fi
    release_pin; restore_settings; ensure_helper
    [ $status -eq 0 ] && break
    echo "Why the app's last process ended:"; adb shell dumpsys activity exit-info app.sliptrail | grep -E "reason|description|timestamp" | head -6
    echo "When the app's activity started and stopped (the phone's log, newest last):"
    adb logcat -b events -v time -d | grep -E "wm_on_(create|restart|start|resume|paused|stop|destroy)_called.*app\.sliptrail" | tail -25 | cut -c1-200
    echo "The crashes in the phone's log:"
    adb logcat -b crash -d | tail -40 | cut -c1-220
    echo "Maestro's last steps and taps:"; grep -E 'RUNNING|FAILED|Tapping at' "$out/$name/debug/maestro.log" 2> /dev/null | tail -30 | cut -c1-240
    if [ $attempt -lt 3 ] && [ $dropped = 1 ]; then echo "The device dropped out: running $name again"; continue; fi
    if [ $attempt -lt 3 ] && lost_the_app; then echo "The app was not on screen: running $name again"; continue; fi
    break
  done
  [ $status -eq 0 ] && verdict=passed || { verdict=FAILED; failed=$((failed + 1)); }
  results+=("$(printf '%-8s %-32s %4ss' "$verdict" "$name" $((SECONDS - start)))")
  [ "$build" = coverage ] && [ "$explore" = 0 ] && { "$root/scripts/coverage-pull.sh" || true; }
  echo "::endgroup::"
done
[ "$build" = coverage ] && [ "$explore" = 1 ] && { "$root/scripts/coverage-pull.sh" || true; }

printf '%s\n' "${results[@]}"
echo "$failed of ${#results[@]} flows failed"
exit $((failed > 125 ? 125 : failed))
