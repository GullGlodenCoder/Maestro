#!/usr/bin/env bash
# run_all.sh — run EVERY HarmonyOS capability flow in a SINGLE Maestro session.
# Maestro starts the HarmonyOS uitest driver ONCE for the whole suite (instead of
# once per flow), which is the dominant cost — so the suite runs far faster. Prints
# Maestro's per-flow + summary output and writes a JUnit report. Logs/screenshots
# land in /tmp/maestro-demo-harmony/.
#   bash run_all.sh ; DEV=<serial> bash run_all.sh
set -uo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO="$(cd "$HERE/../../.." && pwd)"
MAESTRO="$REPO/maestro-cli/build/install/maestro/bin/maestro"
HDC_DIR="/Applications/DevEco-Studio.app/Contents/sdk/default/openharmony/toolchains"
export PATH="$HDC_DIR:$PATH"
[ -x "$MAESTRO" ] || { echo "Local maestro 2.6.0 not built — run ./gradlew :maestro-cli:installDist"; exit 1; }
DEV="${DEV:-$("$HDC_DIR/hdc" list targets | grep -v '\[Empty\]' | head -1)}"
[ -n "$DEV" ] || { echo "No HarmonyOS device connected (hdc list targets)"; exit 1; }

# Keep the screen awake for the whole run — an idle screen-off blanks the display
# and Maestro then finds no elements on the home grid.
hdc -t "$DEV" shell power-shell wakeup >/dev/null 2>&1 || true
hdc -t "$DEV" shell power-shell timeout -o 86400000 >/dev/null 2>&1 || true

mkdir -p /tmp/maestro-demo-harmony

# Ordered flow list: 00_home first (smoke), then the rest alphabetically (skip config.yaml).
flows=()
[ -f "$HERE/00_home.yaml" ] && flows+=("$HERE/00_home.yaml")
for f in $(ls "$HERE"/*.yaml | sed 's#.*/##' | grep -vxE '(config|00_home)\.yaml' | sort); do
  flows+=("$HERE/$f")
done

echo "======================================================"
echo " HarmonyOS capability suite — ${#flows[@]} flows in ONE Maestro session"
echo " Device : $DEV"
echo " Report : /tmp/maestro-demo-harmony/report-harmony.xml"
echo "======================================================"
time "$MAESTRO" --platform HarmonyOS --device "$DEV" test \
  --format JUNIT --output /tmp/maestro-demo-harmony/report-harmony.xml \
  "${flows[@]}"
rc=$?
echo ""
echo "=== HarmonyOS suite finished (exit $rc) — JUnit report: /tmp/maestro-demo-harmony/report-harmony.xml ==="
exit "$rc"
