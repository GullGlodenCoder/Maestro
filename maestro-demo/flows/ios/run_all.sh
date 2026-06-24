#!/usr/bin/env bash
# run_all.sh — build, install, and run every iOS capability flow on the simulator,
# collecting pass/fail and archiving screenshots to /tmp/maestro-demo-ios/.
#
# Usage:
#   bash maestro-demo/flows/ios/run_all.sh
#   SIM=<udid> bash maestro-demo/flows/ios/run_all.sh     # override simulator
#
# Notes:
#   - Uses the locally built Maestro 2.6.0 (pinch/dragAndDrop/edgeSwipe/etc. are
#     not in the released 2.5.1). Build it with: ./gradlew :maestro-cli:installDist
#   - hideKeyboard needs the simulator's software keyboard. If it fails, disable the
#     connected hardware keyboard (Simulator > I/O > Keyboard, or
#     `defaults write com.apple.iphonesimulator ConnectHardwareKeyboard -bool false`)
#     and reboot the simulator (keep Simulator.app open so XCUITest has a UI host).
set -uo pipefail

SIM="${SIM:-5F5FF6A7-3BB6-4E0E-A7D0-BEA57B0A3CC2}"
REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
IOS_DIR="$REPO_ROOT/maestro-demo/ios"
FLOWS_DIR="$REPO_ROOT/maestro-demo/flows/ios"
LOCAL_MAESTRO="$REPO_ROOT/maestro-cli/build/install/maestro/bin/maestro"
MAESTRO="${MAESTRO:-$LOCAL_MAESTRO}"
SHOTS=/tmp/maestro-demo-ios
mkdir -p "$SHOTS"

echo "======================================================"
echo " Maestro Capability Demo — iOS full-suite run"
echo " Simulator : $SIM"
echo " Maestro   : $MAESTRO"
echo " Flows dir : $FLOWS_DIR"
echo " Screenshots: $SHOTS"
echo "======================================================"

echo "=== build + install ==="
bash "$IOS_DIR/build_install.sh" "$SIM" || { echo "build/install failed"; exit 1; }

# 00_home first (smoke), then the rest alphabetically.
ordered=()
[ -f "$FLOWS_DIR/00_home.yaml" ] && ordered+=("$FLOWS_DIR/00_home.yaml")
for f in "$FLOWS_DIR"/*.yaml; do
  b="$(basename "$f")"
  [ "$b" = "config.yaml" ] && continue
  [ "$b" = "00_home.yaml" ] && continue
  ordered+=("$f")
done

pass=0
fail=0
failed=()
for f in "${ordered[@]}"; do
  name="$(basename "$f" .yaml)"
  echo ""
  echo "=== $name ==="
  if "$MAESTRO" --device "$SIM" test "$f"; then
    pass=$((pass + 1))
  else
    fail=$((fail + 1))
    failed+=("$name")
  fi
done

echo ""
echo "======================================================"
echo " PASS=$pass  FAIL=$fail"
[ "$fail" -gt 0 ] && printf ' FAILED: %s\n' "${failed[*]}"
echo " Screenshots: $SHOTS"
echo "======================================================"
exit "$fail"
