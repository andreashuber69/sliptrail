#!/usr/bin/env bash
# Turns the phone on its side and back, and makes Android destroy an activity whenever the app is left; the runner puts both back.
turn() { put_setting system user_rotation "$1"; sleep 2; }
put_setting system accelerometer_rotation 0
put_setting global always_finish_activities 1
turn 1
run_maestro "$root/maestro/parts/27-rotation-2.yaml" || exit 1
turn 0
run_maestro "$root/maestro/parts/27-rotation-3.yaml" || exit 1
turn 1
run_maestro "$root/maestro/parts/27-rotation-4.yaml" || exit 1
turn 0
run_maestro "$root/maestro/parts/27-rotation-5.yaml"
