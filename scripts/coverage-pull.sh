#!/usr/bin/env bash
# Pulls the JaCoCo counters that the coverage build wrote on the connected phone or emulator into app/build/coverage,
# where ./gradlew :app:coverageReport reads them. Run it after a manual test session, before the app's storage is
# cleared or the app uninstalled: the counters live in the app's own files.
set -euo pipefail

root=$(cd "$(dirname "$0")/.." && pwd)
dir=$root/app/build/coverage
mkdir -p "$dir"

# Writes the counters of the running process at once; a process that is not running has none to write.
adb shell content call --uri content://app.sliptrail.coverage --method dump > /dev/null || true
adb exec-out run-as app.sliptrail tar -cf - -C files/coverage . | tar -xf - -C "$dir" ||
  { echo "No coverage files on the device: is the coverage build installed and has it run?"; exit 1; }
echo "$(ls "$dir"/*.exec | wc -l) coverage files in $dir"
