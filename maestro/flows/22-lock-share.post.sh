#!/usr/bin/env bash
sleep 65 # the app locks after more than a minute away
send_share cafe.png || exit 1
run_maestro "$root/maestro/parts/22-lock-share-2.yaml"
