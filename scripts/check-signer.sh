#!/usr/bin/env bash
# Fails unless all the APKs are signed with one and the same certificate. release.yml gives it the APKs that it built and those of the
# last release: Android installs an update only over an APK of the same key, and the app uses only a helper of its own key.
# Usage: scripts/check-signer.sh <apk>...
set -euo pipefail

[ $# -ge 2 ] || { sed -n '2,/^set /p' "$0" | sed '$d' | cut -c3-; exit 2; }
tools=$(ls -d "${ANDROID_HOME:-$HOME/android-sdk}"/build-tools/* | sort -V | tail -1)

first=""
for apk; do
  certificate=$("$tools/apksigner" verify --print-certs "$apk" | sed -n 's/.*certificate SHA-256 digest: //p' | sort -u)
  test -n "$certificate" || { echo "No certificate in $apk"; exit 1; }
  echo "$certificate  ${apk##*/}"
  [ -z "$first" ] && first=$certificate
  [ "$certificate" = "$first" ] || { echo "${apk##*/} is signed with another key than ${1##*/}"; exit 1; }
done
