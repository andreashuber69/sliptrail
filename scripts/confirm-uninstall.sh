#!/usr/bin/env bash
# `adb uninstall` removes an app from every profile of the phone, with its data. maestro-device.sh and install-release-apks.sh call
# this before they remove SlipTrail: it exits 0 if the removal may go ahead. If a profile other than the one in front has the app or the
# OCR helper, it asks, and without a terminal to answer in it says no.
set -euo pipefail

current=$(adb shell am get-current-user < /dev/null | tr -d '\r')
others=()
while IFS=: read -r id name; do
  [ "$id" = "$current" ] && continue
  # A profile that adb may not look into counts as one that has it.
  if ! packages=$(adb shell pm list packages --user "$id" app.sliptrail < /dev/null 2> /dev/null) || grep -q package: <<< "$packages"; then
    others+=("$name (user $id)")
  fi
done < <(adb shell pm list users < /dev/null | sed -n 's/.*UserInfo{\([0-9]*\):\(.*\):[0-9a-f]*}.*/\1:\2/p')
[ ${#others[@]} -gt 0 ] || exit 0

echo "SlipTrail is installed in another profile of this phone too: $(printf '%s, ' "${others[@]}" | sed 's/, $//')."
echo "Removing it deletes it and its data there as well."
[ -t 0 ] || { echo "Nothing was removed. Remove SlipTrail from that profile yourself, or run this in a terminal to be asked."; exit 1; }
read -rp "Remove it from every profile? [y/N] " answer
[[ $answer = [yY]* ]] || { echo "Nothing was removed."; exit 1; }
