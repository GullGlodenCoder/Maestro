#!/usr/bin/env bash
# run_all.sh — run EVERY Android capability flow in a SINGLE Maestro session.
#
# Maestro starts the on-device driver ONCE for the whole suite instead of once per
# flow (the previous run-flow.sh-per-flow loop re-initialised the gRPC driver 24
# times — the dominant cost). The per-flow OEM-ROM safeguards from run-flow.sh are
# lifted here to SESSION scope so they run once for the whole suite:
#   - foreground keeper (HyperOS/EMUI evict the app after launchApp; re-foreground it)
#   - nav-mode switch to 3-button (so edge_swipe's x=0 touches reach the app)
#   - keep-awake (idle screen-off blanks the display -> no elements found)
#   - stale-session cleanup + --no-reinstall-driver
#
# run-flow.sh is unchanged and still the right tool for a single flow / debugging.
#
# Usage:  bash maestro-demo/flows/run_all.sh
#         DEV=<serial> bash maestro-demo/flows/run_all.sh
set -uo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
FLOWS_DIR="$REPO_ROOT/maestro-demo/flows"
LOCAL_MAESTRO="$REPO_ROOT/maestro-cli/build/install/maestro/bin/maestro"
APP_ID="${APP_ID:-dev.maestro.demo}"
OUT=/tmp/maestro-demo
mkdir -p "$OUT"

[ -x "$LOCAL_MAESTRO" ] || { echo "Local maestro 2.6.0 not built — ./gradlew :maestro-cli:installDist"; exit 1; }
DEV="${DEV:-$(adb devices | awk 'NR>1 && $2=="device"{print $1; exit}')}"
[ -n "$DEV" ] || { echo "No Android device (adb devices)"; exit 1; }

# Ordered flow list: 00_home first (smoke), then the rest alphabetically (skip config.yaml).
flows=()
[ -f "$FLOWS_DIR/00_home.yaml" ] && flows+=("$FLOWS_DIR/00_home.yaml")
for f in $(ls "$FLOWS_DIR"/*.yaml | sed 's#.*/##' | grep -vxE '(config|00_home)\.yaml' | sort); do
  flows+=("$FLOWS_DIR/$f")
done

# --- session setup (once) ---------------------------------------------------
# Drop stale Maestro host JVMs + this device's session entry (prevents
# connectToExistingSession false-positives that skip driver startup).
pkill -f "maestro.cli.AppKt" 2>/dev/null || true
if [ -f ~/.maestro/sessions ]; then
  grep -vF "$DEV" ~/.maestro/sessions > ~/.maestro/sessions.tmp 2>/dev/null && mv ~/.maestro/sessions.tmp ~/.maestro/sessions || true
fi
# Keep the screen awake + woken (idle screen-off -> black display -> no elements).
adb -s "$DEV" shell svc power stayon true >/dev/null 2>&1 || true
adb -s "$DEV" shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1 || true
adb -s "$DEV" shell wm dismiss-keyguard >/dev/null 2>&1 || true
# Gesture-nav (navigation_mode=2) edge stubs intercept x=0 touches; switch to
# 3-button for the suite so edge_swipe works, restore on exit.
ORIG_NAV="$(adb -s "$DEV" shell settings get secure navigation_mode 2>/dev/null | tr -d '[:space:]')"
if [ "$ORIG_NAV" = "2" ]; then
  adb -s "$DEV" shell settings put secure navigation_mode 0 >/dev/null 2>&1 || true
else
  ORIG_NAV=""
fi
# Lock rotation so setOrientation sticks (device_orientation flow). HyperOS auto-rotate
# can re-enable and flip the device back between the orientation wait and the assert,
# intermittently failing the flow. Disable it for the suite, restore on exit.
ORIG_AUTOROTATE="$(adb -s "$DEV" shell settings get system accelerometer_rotation 2>/dev/null | tr -d '[:space:]')"
adb -s "$DEV" shell settings put system accelerometer_rotation 0 >/dev/null 2>&1 || true

# --- session-scope foreground keeper ----------------------------------------
# Re-foreground the demo app whenever the OEM ROM evicts it, for the whole run.
KEEPER_FLAG="$(mktemp /tmp/maestro-keeper.XXXXXX)"
(
  while [ -f "$KEEPER_FLAG" ]; do
    fg="$(adb -s "$DEV" shell dumpsys activity activities 2>/dev/null | grep -m1 -iE 'mResumedActivity' | grep -oF "$APP_ID")"
    [ -z "$fg" ] && adb -s "$DEV" shell monkey -p "$APP_ID" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
    sleep 0.8
  done
) >/dev/null 2>&1 &
KEEPER_PID=$!

cleanup() {
  rm -f "$KEEPER_FLAG"
  kill "$KEEPER_PID" 2>/dev/null || true
  [ -n "$ORIG_NAV" ] && adb -s "$DEV" shell settings put secure navigation_mode "$ORIG_NAV" >/dev/null 2>&1 || true
  [ -n "${ORIG_AUTOROTATE:-}" ] && adb -s "$DEV" shell settings put system accelerometer_rotation "$ORIG_AUTOROTATE" >/dev/null 2>&1 || true
}
trap cleanup EXIT

# --- one Maestro session over all flows -------------------------------------
echo "======================================================"
echo " Android capability suite — ${#flows[@]} flows in ONE Maestro session"
echo " Device : $DEV"
echo " Report : $OUT/report-android.xml"
echo "======================================================"
time "$LOCAL_MAESTRO" --device "$DEV" test --no-reinstall-driver \
  --format JUNIT --output "$OUT/report-android.xml" \
  "${flows[@]}"
rc=$?

cleanup
trap - EXIT
echo ""
echo "=== Android suite finished (exit $rc) — JUnit report: $OUT/report-android.xml ==="
exit "$rc"
