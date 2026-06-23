#!/bin/bash
# Regenerate the Xcode project from project.yml, build for the simulator, and install.
# Usage: ./build_install.sh [SIM_UDID]
set -euo pipefail
SIM="${1:-5F5FF6A7-3BB6-4E0E-A7D0-BEA57B0A3CC2}"
cd "$(dirname "$0")"
xcodegen generate >/dev/null
xcodebuild -project MaestroDemo.xcodeproj -scheme MaestroDemo \
  -sdk iphonesimulator -configuration Debug -derivedDataPath build build 2>&1 \
  | tail -1
xcrun simctl install "$SIM" build/Build/Products/Debug-iphonesimulator/MaestroDemo.app
echo "installed dev.maestro.demo on $SIM"
