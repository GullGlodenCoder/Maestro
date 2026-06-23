#!/usr/bin/env bash
# run_all.sh — run every Android capability flow in order, collect results.
#
# Each flow is invoked via maestro-demo/android/run-flow.sh, which handles:
#   - Auto-detecting the connected device
#   - Foregrounding the demo app (keeper loop vs. OEM ROM eviction)
#   - Using the local Maestro 2.6.0 build (supports pinch/dragAndDrop/edgeSwipe)
#   - --no-reinstall-driver (NOT --reinstall-driver=false; see run-flow.sh comment)
#   - Nav-mode switch for edge_swipe on gesture-nav devices
#   - Gated retry on AndroidDriverTimeoutException
#
# Usage:
#   bash maestro-demo/flows/run_all.sh
#
# Override device:
#   DEV=<serial> bash maestro-demo/flows/run_all.sh
#
# Screenshots land in /tmp/maestro-demo/*.png (created by each flow's takeScreenshot).
set -uo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
FLOWS_DIR="$REPO_ROOT/maestro-demo/flows"
RUN_FLOW="$REPO_ROOT/maestro-demo/android/run-flow.sh"

mkdir -p /tmp/maestro-demo

fail=0
pass=0
failed_flows=()

# Enumerate flows in deterministic order; skip config.yaml.
# Run 00_home first (smoke test that the app is installed and the list renders),
# then the rest alphabetically.
all_flows=()
for f in "$FLOWS_DIR"/*.yaml; do
  [ "$(basename "$f")" = "config.yaml" ] && continue
  all_flows+=("$f")
done

# Sort: put 00_home first, then alphabetical.
home_flow=""
other_flows=()
for f in "${all_flows[@]}"; do
  if [ "$(basename "$f")" = "00_home.yaml" ]; then
    home_flow="$f"
  else
    other_flows+=("$f")
  fi
done
sorted_flows=()
[ -n "$home_flow" ] && sorted_flows+=("$home_flow")
sorted_flows+=("${other_flows[@]}")

echo "======================================================"
echo " Maestro Capability Demo — Android full-suite run"
echo " $(date)"
echo " Flows dir : $FLOWS_DIR"
echo " run-flow  : $RUN_FLOW"
echo " Screenshots: /tmp/maestro-demo/"
echo "======================================================"
echo ""

for flow in "${sorted_flows[@]}"; do
  name="$(basename "$flow" .yaml)"
  echo "------------------------------------------------------"
  echo ">>> $name"
  echo "------------------------------------------------------"

  if bash "$RUN_FLOW" "$flow"; then
    echo "    [PASS] $name"
    pass=$((pass + 1))
  else
    echo "    [FAIL] $name"
    fail=$((fail + 1))
    failed_flows+=("$name")
  fi
  echo ""
done

echo "======================================================"
echo " RESULTS: $pass PASS, $fail FAIL  (total: $((pass + fail)))"
if [ ${#failed_flows[@]} -gt 0 ]; then
  echo " FAILED flows:"
  for f in "${failed_flows[@]}"; do
    echo "   - $f"
  done
fi
echo " Screenshots: $(ls /tmp/maestro-demo/*.png 2>/dev/null | wc -l | tr -d ' ') files in /tmp/maestro-demo/"
echo "======================================================"
echo "FAILED: $fail"

[ "$fail" -eq 0 ]
