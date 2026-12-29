# Sourced, not run: makes a signing key in RUNNER_TEMP (a CI run's, or build/ for scripts/maestro-device.sh), if there is none yet,
# and sets the variables that the release builds sign with. Both APKs of a pair need one key, or the helper cannot be bound; nobody
# else needs this one.
key="${RUNNER_TEMP:?}/test.jks"
[ -f "$key" ] || keytool -genkeypair -keystore "$key" -storepass testpass -keypass testpass -alias test \
  -keyalg RSA -keysize 2048 -validity 2 -dname "CN=SlipTrail test"
export KEYSTORE_FILE="$key" KEYSTORE_PASSWORD=testpass KEY_ALIAS=test KEY_PASSWORD=testpass
