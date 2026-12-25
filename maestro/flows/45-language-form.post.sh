#!/usr/bin/env bash
# The language of the app alone, so that Android's own dialogs stay English; the runner clears it after the flow. Android restarts the activity for it, and
# the form comes back from its saved state.
app_locale de-DE
sleep 2
run_maestro "$root/maestro/parts/45-language-form-2.yaml"
