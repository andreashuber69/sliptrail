#!/usr/bin/env bash
sleep 65 # the app locks after more than a minute away, here in the picker
run_maestro "$root/maestro/parts/24-lock-backup-2.yaml"
