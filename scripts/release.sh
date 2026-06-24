#!/usr/bin/env bash
#
# release.sh — test-gated release of the @soulrn/soul-maestro npm package.
#
# The gate is MANDATORY and runs BEFORE anything is built for release or
# published:
#
#   1. unit tests          ./gradlew test
#   2. local CLI           ./gradlew :maestro-cli:installDist
#                          (the demo UI flows drive THIS binary, which embeds the
#                           freshly-built iOS/Android/Harmony drivers)
#   3. UI test suites      Android   — maestro-demo/flows/run_all.sh         (real device)
#                          HarmonyOS — maestro-demo/flows/harmony/run_all.sh (real device)
#                          iOS       — maestro-demo/flows/ios/run_all.sh     (simulator)
#   4. build npm package   scripts/build-soul-maestro-npm.sh
#   5. publish (opt-in)    scripts/publish-soul-maestro.sh   — only when PUBLISH=1
#
# If ANY test fails the script stops immediately: nothing is built for release
# and nothing is published.
#
# Env:
#   PLATFORMS=android,harmony,ios   which UI suites to run        (default: all three)
#   IOS_SIM=<udid>                  simulator for the iOS suite   (default: srn iPhone 16 Pro, iOS 18.3)
#   ANDROID_SERIAL=<serial>         pin the Android device        (default: auto-detect single device)
#   HARMONY_SERIAL=<serial>         pin the HarmonyOS device      (default: auto-detect single device)
#   PUBLISH=1                       actually npm-publish after the gate + build (default: build only)
#   YES=1                           skip publish-soul-maestro.sh's interactive confirm
#
# Usage:
#   scripts/release.sh                       # gate + build, stop before publish
#   PUBLISH=1 scripts/release.sh             # gate + build + publish
#   PLATFORMS=android scripts/release.sh     # gate on Android only (e.g. iterating)
#
set -uo pipefail
cd "$(dirname "$0")/.."
ROOT="$(pwd)"

PLATFORMS="${PLATFORMS:-android,harmony,ios}"
IOS_SIM="${IOS_SIM:-5F5FF6A7-3BB6-4E0E-A7D0-BEA57B0A3CC2}"
PUBLISH="${PUBLISH:-0}"
HDC="/Applications/DevEco-Studio.app/Contents/sdk/default/openharmony/toolchains/hdc"

step() { echo ""; echo "================================================================"; echo ">>> $*"; echo "================================================================"; }
die()  { echo ""; echo "❌ RELEASE ABORTED: $*" >&2; exit 1; }
want() { case ",$PLATFORMS," in *",$1,"*) return 0;; *) return 1;; esac; }

# ---- 0. Preflight ----------------------------------------------------------
step "Preflight (platforms: $PLATFORMS, publish: $PUBLISH)"

# A JDK 17 with jmods is required for the jlink step in build-soul-maestro-npm.sh.
J17="$(/usr/libexec/java_home -v 17 2>/dev/null || echo "${JAVA_HOME:-}")"
[ -d "${J17:-}/jmods" ] || die "need a JDK 17 with jmods for the npm build (found: '${J17:-<none>}'). Install e.g. Amazon Corretto 17."
echo "JDK 17 : $J17"

if want android; then
  n="$(adb devices | awk 'NR>1 && $2=="device"{c++} END{print c+0}')"
  [ "$n" -ge 1 ] || die "Android UI suite requested but no device in 'adb devices'."
  echo "Android: $n device(s)"
fi
if want harmony; then
  [ -x "$HDC" ] || die "HarmonyOS UI suite requested but hdc not found at $HDC."
  ht="$("$HDC" list targets 2>/dev/null | grep -v '\[Empty\]' | head -1)"
  [ -n "$ht" ] || die "HarmonyOS UI suite requested but no device in 'hdc list targets'."
  echo "Harmony: $ht"
fi
if want ios; then
  xcrun simctl list devices 2>/dev/null | grep -q "$IOS_SIM" || die "iOS UI suite requested but simulator $IOS_SIM not found (xcrun simctl list devices)."
  echo "iOS sim: $IOS_SIM"
fi

# ---- 1. Unit tests ---------------------------------------------------------
step "1/5  Unit tests — ./gradlew test"
./gradlew test --continue || die "unit tests failed."

# ---- 2. Local CLI (drives the demo flows) ----------------------------------
step "2/5  Local CLI — ./gradlew :maestro-cli:installDist"
./gradlew :maestro-cli:installDist || die "installDist failed."
[ -x "$ROOT/maestro-cli/build/install/maestro/bin/maestro" ] || die "local maestro binary missing after installDist."

# ---- 3. UI test suites (must all pass) -------------------------------------
if want android; then
  step "3/5  UI: Android (real device)"
  DEV="${ANDROID_SERIAL:-}" bash maestro-demo/flows/run_all.sh || die "Android UI suite failed."
fi
if want harmony; then
  step "3/5  UI: HarmonyOS (real device)"
  DEV="${HARMONY_SERIAL:-}" bash maestro-demo/flows/harmony/run_all.sh || die "HarmonyOS UI suite failed."
fi
if want ios; then
  step "3/5  UI: iOS (simulator $IOS_SIM)"
  # hideKeyboard needs the simulator's *software* keyboard; disable the hardware one.
  defaults write com.apple.iphonesimulator ConnectHardwareKeyboard -bool false 2>/dev/null || true
  xcrun simctl boot "$IOS_SIM" 2>/dev/null || true   # no-op if already booted
  open -a Simulator 2>/dev/null || true              # XCUITest needs a UI host
  xcrun simctl bootstatus "$IOS_SIM" >/dev/null 2>&1 || true
  SIM="$IOS_SIM" bash maestro-demo/flows/ios/run_all.sh || die "iOS UI suite failed."
fi

# ---- 4. Build the npm package ----------------------------------------------
step "4/5  Build — scripts/build-soul-maestro-npm.sh"
bash scripts/build-soul-maestro-npm.sh || die "npm package build failed."

# ---- 5. Publish (opt-in) ---------------------------------------------------
if [ "$PUBLISH" = "1" ]; then
  step "5/5  Publish — scripts/publish-soul-maestro.sh"
  bash scripts/publish-soul-maestro.sh || die "publish failed."
  echo ""
  echo "✅ Released."
else
  step "5/5  Build complete — publish SKIPPED (PUBLISH != 1)"
  echo "All tests passed and the package is built at maestro-cli/build/npm."
  echo "To publish:  YES=1 PUBLISH=1 scripts/release.sh   (re-runs the gate)"
  echo "         or:  scripts/publish-soul-maestro.sh      (publishes the already-built package)"
fi
