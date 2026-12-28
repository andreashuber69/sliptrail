#!/usr/bin/env bash
# Android destroys the activity whenever the app is left, so the backup screen is made anew under the file picker, as when
# the phone is turned there; the password must still be there. The runner puts the setting back.
put_setting global always_finish_activities 1
