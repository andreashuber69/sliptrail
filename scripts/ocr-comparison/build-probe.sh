#!/usr/bin/env bash
# Compiles the parser of :core and Probe.kt into <out-dir>/probe with a plain kotlinc, no Gradle.
# Usage: KOTLINC=/path/to/unpacked/kotlinc scripts/ocr-comparison/build-probe.sh <out-dir>
set -euo pipefail

root=$(cd "$(dirname "$0")/../.." && pwd)
core=$root/core/src/main/kotlin/app/sliptrail/core
"$KOTLINC/bin/kotlinc" -jvm-target 21 -nowarn "$core"/Money.kt "$core"/Share.kt "$core"/parser/*.kt \
  "$root"/scripts/ocr-comparison/Probe.kt -d "$1/probe"
