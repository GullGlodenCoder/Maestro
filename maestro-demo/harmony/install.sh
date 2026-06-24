#!/usr/bin/env bash
# Install the signed HAP onto the connected HarmonyOS device via hdc.
# Usage: bash install.sh           (auto-detect device)
#        DEV=<serial> bash install.sh
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
HDC="/Applications/DevEco-Studio.app/Contents/sdk/default/openharmony/toolchains/hdc"
HAP="$ROOT/entry/build/default/outputs/default/entry-default-signed.hap"
[ -f "$HAP" ] || { echo "HAP not built — run build.sh first"; exit 1; }
DEV="${DEV:-$("$HDC" list targets | grep -v '\[Empty\]' | head -1)}"
[ -n "$DEV" ] || { echo "No HarmonyOS device connected (hdc list targets)"; exit 1; }
echo "Installing $(basename "$HAP") → $DEV"
"$HDC" -t "$DEV" install -r "$HAP"
