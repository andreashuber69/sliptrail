#!/usr/bin/env bash
# Takes pictures of every screen, dialog and menu, to look through before a release: runs the walks of maestro/screenshots on an
# emulator, with made-up data (maestro/screenshots/data.py), in one language, with the normal and the largest font. It also makes
# the report files that test O1 of docs/TESTING.md looks at (maestro/screenshots/reports.yaml).
#
# Usage: scripts/screenshots.sh [--language de|de-CH|en] [--font normal|large|both] [--apks DIR] [--no-reports] [walk.yaml...]
#   --language  of the app and the reports. Default de.
#   --font      normal (scale 1.0), large (2.0, the largest that Android offers) or both. Default both.
#   --apks      the release APKs, as scripts/maestro-device.sh takes them; without it, they are built.
#   --no-reports leaves the report files out.
# The emulator gets the screen of the owner's phone (1008 x 2244 at density 360) for the time of the run. A phone is refused,
# since the walks clear the app's data. The pictures go to build/screenshots/<language>/<font>/, with failed.txt naming the
# walks that did not get to their end, and the report files to build/screenshots/<language>/reports/; scripts/screenshot-page.py
# makes a page of the pictures. Exit status: the number of failed walks.
set -uo pipefail

root=$(cd "$(dirname "$0")/.." && pwd)
language=de font=both apks="" reports=1 walks=()
while [ $# -gt 0 ]; do
  case $1 in
    --language) language=$2; shift 2 ;;
    --font) font=$2; shift 2 ;;
    --apks) apks=$2; shift 2 ;;
    --no-reports) reports=0; shift ;;
    -h|--help) sed -n '2,/^set /p' "$0" | sed '$d' | cut -c3-; exit 0 ;;
    -*) echo "Unknown option $1 (see --help)"; exit 2 ;;
    *) walks+=("$1"); shift ;;
  esac
done
case $language in
  de) locale=de ;;
  de-CH) locale=de-CH ;;
  en) locale=en-US ;;
  *) echo "--language is de, de-CH or en"; exit 2 ;;
esac
case $font in
  normal|large) fonts=("$font") ;;
  both) fonts=(normal large) ;;
  *) echo "--font is normal, large or both"; exit 2 ;;
esac
[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1 ] || { echo "Start an emulator: the walks clear the app's data, so a phone is refused"; exit 2; }
[ ${#walks[@]} -gt 0 ] || walks=("$root"/maestro/screenshots/[0-9]*.yaml)

out=$root/build/screenshots
mkdir -p "$out"
python3 "$root/maestro/screenshots/data.py" "$out/screenshots.zip" || exit 2
python3 "$root/scripts/maestro-strings.py" "$language" "$out/strings.js" || exit 2

# The owner's phone: 448 x 997 dp, gesture navigation, and a status bar that does not change from picture to picture.
demo() { adb shell am broadcast -a com.android.systemui.demo -e command "$@" > /dev/null; }
restore_screen() {
  demo exit
  adb shell wm size reset
  adb shell wm density reset
}
trap restore_screen EXIT
adb shell wm size 1008x2244
adb shell wm density 360
adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural > /dev/null
# The system UI starts over for the new screen and would forget the demo's status bar.
sleep 10
adb shell settings put global sysui_demo_allowed 1
demo enter
demo clock -e hhmm 0900
demo battery -e level 100 -e plugged false
demo notifications -e visible false
demo network -e wifi show -e level 4 -e airplane hide -e mobile hide

failed=0 installed=()
for scale_name in "${fonts[@]}"; do
  [ "$scale_name" = large ] && scale=2.0 || scale=1.0
  rm -rf "$root"/build/maestro/[0-9][0-9]-*
  SHOTS_LOCALE=$locale SHOTS_FONT_SCALE=$scale "$root/scripts/maestro-device.sh" --build release ${apks:+--apks "$apks"} ${installed[@]+"${installed[@]}"} \
    "${walks[@]}" 2>&1 | tee "$out/$language-$scale_name.log"
  status=${PIPESTATUS[0]}
  failed=$((failed + status))
  installed=(--no-install)
  dir=$out/$language/$scale_name
  rm -rf "$dir"
  mkdir -p "$dir"
  # The newest copy of a name wins, which is that of a walk's last attempt.
  find "$root/build/maestro" -name '[0-9][0-9]-[0-9][0-9]-*.png' -printf '%T@ %p\n' | sort -n | cut -d' ' -f2- |
    while read -r file; do cp "$file" "$dir"; done
  sed -nE 's/^(FAILED|NOT RUN) +([^ ]+).*/\2/p' "$out/$language-$scale_name.log" > "$dir/failed.txt"
  echo "$(find "$dir" -name '*.png' | wc -l) pictures in $dir"
done

# The report files, whatever the font: the reports do not depend on it. What the walk left in Downloads is pulled; the second
# file of a name is the report in the other language.
if [ "$reports" = 1 ]; then
  SHOTS_LOCALE=$locale SHOTS_FONT_SCALE=1.0 "$root/scripts/maestro-device.sh" --build release ${apks:+--apks "$apks"} --no-install \
    "$root/maestro/screenshots/reports.yaml"
  failed=$((failed + $?))
  dir=$out/$language/reports
  rm -rf "$dir"
  mkdir -p "$dir"
  other=English
  [ "$language" = en ] && other=German
  adb shell 'cd /sdcard/Download && ls -1 Demo-*' 2> /dev/null | tr -d '\r' | while read -r name; do
    adb pull "/sdcard/Download/$name" "$dir/${name/ (1)/-$other}" < /dev/null > /dev/null
  done
  echo "$(find "$dir" -type f | wc -l) report files in $dir"
fi
exit $((failed > 125 ? 125 : failed))
