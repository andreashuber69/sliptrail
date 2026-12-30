#!/usr/bin/env bash
sleep 65 # the app locks after more than a minute away, here in the picker
run_maestro "$root/maestro/parts/54-lock-report-2.yaml"
