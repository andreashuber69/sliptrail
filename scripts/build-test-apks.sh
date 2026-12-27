#!/usr/bin/env bash
# Builds the two APKs that CI's flows run on, for an x86_64 emulator, and copies them to a folder: the coverage build with the
# debug key, or the release build with a key made for the run (scripts/test-key.sh).
# Usage: scripts/build-test-apks.sh coverage|release <folder>
set -euo pipefail

build=$1
folder=$2
case $build in
  coverage)
    ./gradlew :app:assembleCoverage :ocr:assembleDebug -Pabi=x86_64
    apks=(app/build/outputs/apk/coverage/sliptrail-*.apk ocr/build/outputs/apk/debug/sliptrail-ocr-*.apk)
    ;;
  release)
    . "$(dirname "$0")/test-key.sh"
    ./gradlew :app:assembleRelease :ocr:assembleRelease -Pabi=x86_64
    scripts/check-ocr-apk.sh ocr/build/outputs/apk/release/sliptrail-ocr-*.apk
    apks=(app/build/outputs/apk/release/sliptrail-*.apk ocr/build/outputs/apk/release/sliptrail-ocr-*.apk)
    ;;
  *)
    echo "Usage: $0 coverage|release <folder>" >&2
    exit 2
    ;;
esac
mkdir -p "$folder"
cp "${apks[@]}" "$folder"
