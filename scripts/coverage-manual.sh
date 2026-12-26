#!/usr/bin/env bash
# Adds the manual tests of the phone to the coverage report of the commit that its coverage build was built from (docs/TESTING.md,
# Part 1 step 6): looks up the release TAG, a draft too, for the commit that release.yml built it from, checks that the phone holds the
# coverage build of that release, pulls the counters (scripts/coverage-pull.sh) and starts the workflow coverage-manual.yml with them,
# packed by scripts/coverage-pack.py. Needs gh, signed in to an account that may run the workflow, and the one phone that adb sees
# (ANDROID_SERIAL picks one of several). The inputs of a run are public: the commit and the packed counters, which hold no receipt data.
# Counters pulled earlier in the session, before a test cleared the app's data, are in app/build/coverage and added up with these. Of
# the files there only the phone's that were written after the coverage APK of the release was uploaded are packed: a file of an
# earlier build, of an earlier session or from CI is left out, and the script says how many.
# Usage: scripts/coverage-manual.sh TAG
set -euo pipefail
shopt -s nullglob

[ $# -eq 1 ] || { sed -n '2,/^set /p' "$0" | sed '$d' | cut -c3-; exit 2; }
root=$(cd "$(dirname "$0")/.." && pwd)
repo=andreashuber69/sliptrail
export TAG=$1
command -v adb > /dev/null || { echo "adb is not on the PATH"; exit 2; }
command -v gh > /dev/null || { echo "gh is not on the PATH (https://cli.github.com)"; exit 2; }
[ "$(adb devices | grep -cw device)" -eq 1 ] || [ -n "${ANDROID_SERIAL:-}" ] || { echo "Connect exactly one device, or set ANDROID_SERIAL"; exit 2; }

# A draft is in the list of releases only (see fetch-release-apks.sh). release.yml gives the release its commit as the target; the build
# number in the name of the APK is the version code of the app, and the APK's upload time is the earliest a counter of it can have.
release=$(gh api "repos/$repo/releases" --paginate --jq '.[] | select(.tag_name == $ENV.TAG) | .target_commitish as $commit |
  .assets[] | select(.name | test("^sliptrail-[0-9].*-coverage\\.apk$")) | "\($commit) \(.name) \(.created_at | fromdateiso8601)"')
[ "$(wc -l <<< "$release")" -eq 1 ] && [ -n "$release" ] || { echo "Release $TAG has not exactly one coverage APK (is gh signed in with access to $repo?)"; exit 1; }
read -r commit apk uploaded <<< "$release"
[[ $commit =~ ^[0-9a-f]{40}$ ]] || { echo "Release $TAG targets $commit, not a commit: start coverage-manual.yml by hand (docs/TESTING.md)"; exit 1; }
build=${apk%-coverage.apk}
build=${build##*.}

installed=$(adb shell pm list packages --show-versioncode app.sliptrail | tr -d '\r' | sed -n 's/^package:app\.sliptrail versionCode:\([0-9]*\).*/\1/p')
[ "$installed" = "$build" ] ||
  { echo "The phone holds build ${installed:-none} of app.sliptrail, but $apk is build $build: scripts/install-release-apks.sh $TAG coverage --uninstall"; exit 1; }
"$root/scripts/coverage-pull.sh"

# The name of a file is the time in ms and the process of the phone that wrote it; the unit tests' files and CI's have other names or are older.
files=() left=()
for file in "$root"/app/build/coverage/*.exec; do
  name=${file##*/}
  if [[ $name =~ ^([0-9]+)-[0-9]+\.exec$ ]] && [ $((10#${BASH_REMATCH[1]})) -ge $((uploaded * 1000)) ]; then files+=("$file"); else left+=("$name"); fi
done
[ ${#left[@]} -eq 0 ] || echo "Left out ${#left[@]} files in app/build/coverage that the phone did not write after $apk was uploaded, such as ${left[0]}"
[ ${#files[@]} -gt 0 ] || { echo "The phone has no counters of $apk: run tests on it first"; exit 1; }

counters=$("$root/scripts/coverage-pack.py" "${files[@]}")
gh workflow run coverage-manual.yml --repo "$repo" -f commit="$commit" -f counters="$counters"
echo "Started for commit $commit; the runs: https://github.com/$repo/actions/workflows/coverage-manual.yml"
