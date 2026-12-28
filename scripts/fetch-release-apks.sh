#!/usr/bin/env bash
# Downloads the two signed APKs of a release, a draft included, with gh (signed in to an account that can read the repository).
# Files that are in DIR already are kept, except the APKs of an earlier build of the same draft (each build has its own build number in
# the file names), which are removed. `scripts/maestro-device.sh --release TAG` and `scripts/install-release-apks.sh` call this.
# Usage: scripts/fetch-release-apks.sh TAG DIR
set -euo pipefail

[ $# -eq 2 ] || { sed -n '2,/^set /p' "$0" | sed '$d' | cut -c3-; exit 2; }
repo=andreashuber69/sliptrail
export TAG=$1 DIR=$2
export NAMES='^sliptrail-(ocr-)?[0-9].*[0-9]\.apk$'
command -v gh > /dev/null || { echo "gh is not on the PATH (https://cli.github.com)"; exit 2; }

# gh release download does not find a draft by its tag, so the assets come from the list of releases.
assets=$(gh api "repos/$repo/releases" --paginate --jq '.[] | select(.tag_name == $ENV.TAG) | .assets[] | select(.name | test($ENV.NAMES)) | "\(.id) \(.name)"')
[ -n "$assets" ] || { echo "Release $TAG has no APKs (is gh signed in with access to $repo?)"; exit 1; }
mkdir -p "$DIR"
while read -r id name; do
  [ -f "$DIR/$name" ] && continue
  gh api -H "Accept: application/octet-stream" "repos/$repo/releases/assets/$id" > "$DIR/$name.part"
  mv "$DIR/$name.part" "$DIR/$name"
done <<< "$assets"
# What an earlier build of the draft left in DIR would be found before the new one (maestro-device.sh takes the first match).
for file in "$DIR"/*.apk; do
  name=${file##*/}
  if [[ $name =~ $NAMES ]] && ! grep -qF " $name" <<< "$assets"; then rm "$file"; fi
done
