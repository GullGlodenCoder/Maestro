#!/usr/bin/env bash
# Run one HarmonyOS demo flow on the connected device with the local 2.6.0 CLI.
#   bash run-flow.sh tap.yaml
#   DEV=<serial> bash run-flow.sh tap.yaml
set -euo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO="$(cd "$HERE/../../.." && pwd)"
MAESTRO="$REPO/maestro-cli/build/install/maestro/bin/maestro"
HDC_DIR="/Applications/DevEco-Studio.app/Contents/sdk/default/openharmony/toolchains"
export PATH="$HDC_DIR:$PATH"
[ -x "$MAESTRO" ] || { echo "Local maestro 2.6.0 not built — run ./gradlew :maestro-cli:installDist from the repo root"; exit 1; }
DEV="${DEV:-$("$HDC_DIR/hdc" list targets | grep -v '\[Empty\]' | head -1)}"
[ -n "$DEV" ] || { echo "No HarmonyOS device connected (hdc list targets)"; exit 1; }
# Keep the screen awake — an idle screen-off blanks the display and Maestro then
# finds no elements (see run_all.sh / the Android runner for the same fix).
hdc -t "$DEV" shell power-shell wakeup >/dev/null 2>&1 || true
hdc -t "$DEV" shell power-shell timeout -o 86400000 >/dev/null 2>&1 || true
exec "$MAESTRO" --platform HarmonyOS --device "$DEV" test "$@"
