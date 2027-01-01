#!/usr/bin/env bash
send_share dates.png || exit 1
# As a run with a report, as the runner's own are: without one, Maestro failed here without saying why.
run_maestro --format junit --output "$root/build/maestro/10-scan-post.xml" --test-output-dir "$root/build/maestro/10-scan-post" \
  "$root/maestro/screenshots/parts/shared.yaml"
