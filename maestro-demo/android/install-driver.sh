#!/usr/bin/env bash
# install-driver.sh — provision the Maestro driver on the connected device via `adb install`.
# Maestro's own dadb-based driver install fails on some OEM ROMs (Xiaomi HyperOS:
# INSTALL_FAILED_USER_RESTRICTED). `adb install` works there. Run this ONCE per new device,
# then run flows with run-flow.sh (which uses --no-reinstall-driver so maestro never
# attempts its failing internal install). Requires a built CLI (./gradlew :maestro-cli:installDist).
set -uo pipefail
DEV="${DEV:-$(adb devices | awk 'NR>1 && $2=="device"{print $1; exit}')}"
REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
RES="$REPO_ROOT/maestro-client/build/resources/main"
APP="$RES/maestro-app.apk"        # dev.mobile.maestro (gRPC driver)
SERVER="$RES/maestro-server.apk"  # dev.mobile.maestro.test (instrumentation)
for f in "$APP" "$SERVER"; do
  [ -f "$f" ] || { echo "missing $f — build the CLI: ./gradlew :maestro-cli:installDist" >&2; exit 1; }
done
echo "Provisioning Maestro driver on $DEV ..."
adb -s "$DEV" install -r -t "$APP"
adb -s "$DEV" install -r -t "$SERVER"
echo "Installed driver packages:"
adb -s "$DEV" shell pm list packages | grep "dev.mobile.maestro"
