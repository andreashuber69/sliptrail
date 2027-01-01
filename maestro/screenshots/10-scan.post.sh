#!/usr/bin/env bash
send_share dates.png || exit 1
run_maestro --test-output-dir "$root/build/maestro/10-scan-post" "$root/maestro/screenshots/parts/shared.yaml"
