#!/usr/bin/env bash
# Installs the Android SDK that the build needs and points Gradle at it. Safe to rerun.
set -euo pipefail

tools_zip=commandlinetools-linux-17093898_latest.zip
tools_sha256=c71a5ad028f8cd0ed744b0876beb0007f93d082a7ba3e215685bb2b6420da9d3
platform=android-37.1
build_tools=36.0.0

root=$(cd "$(dirname "$0")/.." && pwd)
sdk=${ANDROID_HOME:-$HOME/android-sdk}
sdkmanager=$sdk/cmdline-tools/latest/bin/sdkmanager

if [ ! -x "$sdkmanager" ]; then
  tmp=$(mktemp -d)
  trap 'rm -rf "$tmp"' EXIT
  curl -fsSL -o "$tmp/tools.zip" "https://dl.google.com/android/repository/$tools_zip"
  echo "$tools_sha256  $tmp/tools.zip" | sha256sum -c --quiet
  unzip -q "$tmp/tools.zip" -d "$tmp"
  mkdir -p "$sdk/cmdline-tools"
  mv "$tmp/cmdline-tools" "$sdk/cmdline-tools/latest"
fi

"$sdkmanager" --licenses < <(yes) > /dev/null
"$sdkmanager" --install "platforms;$platform" "build-tools;$build_tools" > /dev/null
echo "sdk.dir=$sdk" > "$root/local.properties"
echo "Android SDK ready in $sdk"
