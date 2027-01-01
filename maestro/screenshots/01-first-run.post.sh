#!/usr/bin/env bash
# A share while there is no account says to make one first.
adb shell pm clear app.sliptrail > /dev/null
app_locale "$SHOTS_LOCALE"
send_share cafe.png || exit 1
# As a run with a report, as the runner's own are: without one, Maestro failed here without saying why.
run_maestro --format junit --output "$root/build/maestro/01-first-run-post.xml" --test-output-dir "$root/build/maestro/01-first-run-post" \
  "$root/maestro/screenshots/parts/shared-no-account.yaml"
