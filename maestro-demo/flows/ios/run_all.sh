#!/usr/bin/env bash
# run_all.sh — build+install the iOS demo, then run EVERY iOS capability flow in a
# SINGLE Maestro session. Maestro starts the XCUITest driver ONCE for the whole
# suite (instead of once per flow), which is the dominant cost — so the suite runs
# in a fraction of the per-flow time. Prints Maestro's per-flow + summary output and
# writes a JUnit report. Screenshots land in /tmp/maestro-demo-ios/ (per-flow paths).
#
# Usage:
#   bash maestro-demo/flows/ios/run_all.sh
#   SIM=<udid> bash maestro-demo/flows/ios/run_all.sh     # override simulator
#
# Notes:
#   - Uses the locally built Maestro 2.6.0 (./gradlew :maestro-cli:installDist).
#   - hideKeyboard needs the simulator's software keyboard; if it fails, disable the
#     hardware keyboard (`defaults write com.apple.iphonesimulator ConnectHardwareKeyboard -bool false`)
#     and reboot the simulator (keep Simulator.app open so XCUITest has a UI host).
set -uo pipefail

SIM="${SIM:-5F5FF6A7-3BB6-4E0E-A7D0-BEA57B0A3CC2}"
REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
IOS_DIR="$REPO_ROOT/maestro-demo/ios"
FLOWS_DIR="$REPO_ROOT/maestro-demo/flows/ios"
MAESTRO="${MAESTRO:-$REPO_ROOT/maestro-cli/build/install/maestro/bin/maestro}"
SHOTS=/tmp/maestro-demo-ios
mkdir -p "$SHOTS"

[ -x "$MAESTRO" ] || { echo "Local maestro 2.6.0 not built — ./gradlew :maestro-cli:installDist"; exit 1; }

# Ensure the simulator is booted with Simulator.app open (XCUITest needs a UI host).
# An idle sim can power off; boot it (no-op if already up) so build_install's
# `simctl install` and the flows don't hit SimError "current state: Shutdown".
# Also force the software keyboard (hideKeyboard needs it).
defaults write com.apple.iphonesimulator ConnectHardwareKeyboard -bool false 2>/dev/null || true
# ConnectHardwareKeyboard is read at boot, so (re)boot from a clean state — a sim already
# booted with the hardware keyboard attached fails hide_keyboard (no software keyboard).
xcrun simctl shutdown "$SIM" 2>/dev/null || true
xcrun simctl boot "$SIM" 2>/dev/null || true
open -a Simulator 2>/dev/null || true
xcrun simctl bootstatus "$SIM" >/dev/null 2>&1 || true

echo "=== build + install ==="
bash "$IOS_DIR/build_install.sh" "$SIM" || { echo "build/install failed"; exit 1; }

# Ordered flow list: 00_home first (smoke), then the rest alphabetically (skip config.yaml).
flows=()
[ -f "$FLOWS_DIR/00_home.yaml" ] && flows+=("$FLOWS_DIR/00_home.yaml")
for f in $(ls "$FLOWS_DIR"/*.yaml | sed 's#.*/##' | grep -vxE '(config|00_home)\.yaml' | sort); do
  flows+=("$FLOWS_DIR/$f")
done

echo "======================================================"
echo " iOS capability suite — ${#flows[@]} flows in ONE Maestro session"
echo " Simulator : $SIM"
echo " Report    : $SHOTS/report-ios.xml"
echo "======================================================"
time "$MAESTRO" --device "$SIM" test --format JUNIT --output "$SHOTS/report-ios.xml" "${flows[@]}"
rc=$?
echo ""
echo "=== iOS suite finished (exit $rc) — JUnit report: $SHOTS/report-ios.xml ==="
exit "$rc"
