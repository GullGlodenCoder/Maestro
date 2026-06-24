#!/usr/bin/env bash
# Run every HarmonyOS demo flow on the connected device, in order, and summarise.
# 00_home runs first, then the rest alphabetically. Screenshots + per-flow logs
# land in /tmp/maestro-demo-harmony/.  Exits non-zero if any flow fails.
#   bash run_all.sh
#   DEV=<serial> bash run_all.sh
set -uo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO="$(cd "$HERE/../../.." && pwd)"
MAESTRO="$REPO/maestro-cli/build/install/maestro/bin/maestro"
HDC_DIR="/Applications/DevEco-Studio.app/Contents/sdk/default/openharmony/toolchains"
export PATH="$HDC_DIR:$PATH"
[ -x "$MAESTRO" ] || { echo "Local maestro 2.6.0 not built — run ./gradlew :maestro-cli:installDist from the repo root"; exit 1; }
DEV="${DEV:-$("$HDC_DIR/hdc" list targets | grep -v '\[Empty\]' | head -1)}"
[ -n "$DEV" ] || { echo "No HarmonyOS device connected (hdc list targets)"; exit 1; }

# Keep the screen awake for the whole run. An idle screen-off blanks the display
# and Maestro then finds no elements on the home list (same failure mode seen on
# Android with screen_off_timeout). wakeup turns it on now; timeout -o defers the
# auto screen-off well past the suite's duration.
hdc -t "$DEV" shell power-shell wakeup >/dev/null 2>&1 || true
hdc -t "$DEV" shell power-shell timeout -o 86400000 >/dev/null 2>&1 || true

echo "Device: $DEV"
mkdir -p /tmp/maestro-demo-harmony
rest=$(ls "$HERE"/*.yaml | sed 's#.*/##' | grep -vE '^(config|00_home)\.yaml$' | sort)
fail=0; pass=0
run_one() { "$MAESTRO" --platform HarmonyOS --device "$DEV" test "$HERE/$1" >"/tmp/maestro-demo-harmony/$2.log" 2>&1; }
for f in 00_home.yaml $rest; do
  name="${f%.yaml}"
  printf "%-22s " "$name"
  if run_one "$f" "$name"; then
    echo "[PASS]"; pass=$((pass + 1))
  elif run_one "$f" "$name"; then
    # HarmonyOS uitest can hiccup on long back-to-back runs; one retry settles it.
    echo "[PASS] (retry)"; pass=$((pass + 1))
  else
    echo "[FAIL]  (see /tmp/maestro-demo-harmony/$name.log)"; fail=$((fail + 1))
  fi
done
echo "----------------------------------------"
echo "PASSED: $pass   FAILED: $fail"
[ "$fail" -eq 0 ]
