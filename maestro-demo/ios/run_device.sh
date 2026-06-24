#!/usr/bin/env bash
# run_device.sh — build + sign + install the demo on a physical iPhone and run the
# iOS flows on it. Works around the one gap in maestro's real-device support: it
# connects to the driver at 127.0.0.1:<port> but on a device the runner listens
# ON the device, so we bridge each run's port with `iproxy <port>:<port> -u <udid>`.
#
# Requires: a signing identity + a provisioning profile that includes this device
# (here: the soul `com.soulapp.cn.*` wildcard) and `iproxy` (brew install libimobiledevice).
#
# Usage: bash maestro-demo/ios/run_device.sh [flow ...]   # default: all flows
set -uo pipefail

HW="${HW:-00008120-0018458E2EA1A01E}"                 # hardware UDID (maestro --device)
DEV="${DEV:-FEF64719-1B71-504F-9343-A9B06C6794D5}"     # devicectl identifier
BUNDLE="${BUNDLE:-com.soulapp.cn.maestrodemo}"         # matches the wildcard profile
TEAM="${TEAM:-M45G2F887R}"
PROFILE="${PROFILE:-match Development com.soulapp.cn.*}"
REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
IOS_DIR="$REPO_ROOT/maestro-demo/ios"
FLOWS_DIR="$REPO_ROOT/maestro-demo/flows/ios"
LOCAL_MAESTRO="$REPO_ROOT/maestro-cli/build/install/maestro/bin/maestro"
MAESTRO="${MAESTRO:-$LOCAL_MAESTRO}"
APP="$IOS_DIR/build-device/Build/Products/Debug-iphoneos/MaestroDemo.app"
DFLOWS=/tmp/maestro-demo-ios-device
mkdir -p "$DFLOWS"

echo "=== build + sign for device (bundle $BUNDLE) ==="
( cd "$IOS_DIR" && xcodegen generate >/dev/null 2>&1
  xcodebuild -project MaestroDemo.xcodeproj -scheme MaestroDemo -sdk iphoneos -configuration Debug \
    -derivedDataPath build-device \
    PRODUCT_BUNDLE_IDENTIFIER="$BUNDLE" CODE_SIGNING_ALLOWED=YES CODE_SIGN_STYLE=Manual \
    DEVELOPMENT_TEAM="$TEAM" CODE_SIGN_IDENTITY="Apple Development" \
    PROVISIONING_PROFILE_SPECIFIER="$PROFILE" build 2>&1 | tail -1 )

# Which flows
if [ "$#" -gt 0 ]; then names=("$@"); else
  names=(); for f in "$FLOWS_DIR"/*.yaml; do b="$(basename "$f" .yaml)"; [ "$b" = config ] && continue; names+=("$b"); done
fi

run_one() {
  local name="$1" src="$FLOWS_DIR/$1.yaml" dflow="$DFLOWS/$1.yaml"
  # device flow = same flow with the device bundle id
  sed "s/dev\.maestro\.demo/$BUNDLE/g" "$src" > "$dflow"
  xcrun devicectl device install app --device "$DEV" "$APP" >/dev/null 2>&1
  xcrun devicectl device info details --device "$DEV" >/dev/null 2>&1   # prime tunnel
  ls -d ~/.maestro/tests/*/ 2>/dev/null > /tmp/.dirs_before
  "$MAESTRO" --device "$HW" test "$dflow" > "/tmp/.dev_$name.out" 2>&1 &
  local mpid=$! port="" rundir=""
  for _ in $(seq 1 40); do
    rundir=$(ls -dt ~/.maestro/tests/*/ 2>/dev/null | grep -vxF -f /tmp/.dirs_before | head -1)
    [ -n "$rundir" ] && port=$(grep -ohE "using port [0-9]+" "$rundir/maestro.log" 2>/dev/null | grep -oE "[0-9]+" | head -1)
    [ -n "$port" ] && break; sleep 1
  done
  local ipid=""
  [ -n "$port" ] && { iproxy "$port:$port" -u "$HW" >/dev/null 2>&1 & ipid=$!; }
  wait $mpid 2>/dev/null; local rc=$?
  kill ${ipid:-0} 2>/dev/null
  return $rc
}

pass=0; fail=0; failed=()
for n in "${names[@]}"; do
  echo ""; echo "=== $n ==="
  if run_one "$n"; then echo "✅ $n"; pass=$((pass+1)); else echo "❌ $n"; fail=$((fail+1)); failed+=("$n"); fi
done
echo ""; echo "==== device PASS=$pass FAIL=$fail ===="
[ "$fail" -gt 0 ] && printf 'FAILED: %s\n' "${failed[*]}"
exit "$fail"
