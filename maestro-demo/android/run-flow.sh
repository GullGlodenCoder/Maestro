#!/usr/bin/env bash
# run-flow.sh <flow.yaml> [extra maestro args] — run a Maestro flow on the connected
# Android device, working around a launch-path quirk seen on aggressive OEM ROMs:
#
#   Maestro's `launchApp` issues a background activity start from the driver UID
#   (dev.mobile.maestro). On Huawei EMUI 13 (HwActivityTaskManagerServiceEx intercepts:
#   "isNeedIntercept = true ... result: 102") AND on Xiaomi HyperOS / Android 16, the
#   app's Activity is created but NOT brought to the foreground in time — the launcher
#   stays on top and Maestro asserts against it. (The launcher even has an icon labelled
#   "Maestro Capability Demo", so the first assert falsely passes while the real screen
#   content — e.g. the "Tap" row — is missing.)
#
# Workaround: while Maestro runs, a background loop keeps the demo app foregrounded by
# re-launching it via `monkey ... LAUNCHER` whenever the OEM ROM evicts it. The app is
# correct — verified by reading the hierarchy with the app foregrounded (text + ids all
# present). Verified GREEN on both Huawei AKC7N18320011327 (EMUI) and Xiaomi
# 0C05BC8001A00540 (HyperOS, Android 16).
#
# Usage: bash maestro-demo/android/run-flow.sh maestro-demo/flows/00_home.yaml
set -uo pipefail
# Auto-detect the single connected device (survives device swaps, e.g. Huawei→Xiaomi);
# override with DEV=<serial> when more than one device is attached.
DEV="${DEV:-$(adb devices | awk 'NR>1 && $2=="device"{print $1; exit}')}"
APP_ID="${APP_ID:-dev.maestro.demo}"
FLOW="${1:?usage: run-flow.sh <flow.yaml> [extra maestro args]}"
shift || true

# Prefer the local v2.6.0 build (supports pinch/dragAndDrop/edgeSwipe) over the
# installed v2.5.1 which lacks those commands.
REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
LOCAL_MAESTRO="$REPO_ROOT/maestro-cli/build/install/maestro/bin/maestro"
if [ -x "$LOCAL_MAESTRO" ]; then
  maestro() { "$LOCAL_MAESTRO" "$@"; }
else
  echo "WARN: local maestro 2.6.0 not found at $LOCAL_MAESTRO" >&2
  echo "      gesture flows (pinch/dragAndDrop/edgeSwipe) need it. Build with:" >&2
  echo "      ./gradlew :maestro-cli:installDist" >&2
fi

# Kill any stale Maestro host processes to prevent session-store false-positives.
# A background `maestro hierarchy` or crashed run leaves an active heartbeat in
# ~/.maestro/sessions; the next run sees it and skips driver startup entirely
# (connectToExistingSession=true → openDriver=false). Killing all AppKt JVMs and
# clearing the store prevents that.
pkill -f "maestro.cli.AppKt" 2>/dev/null || true
# Drop only THIS device's stale session entry (not the whole global store).
if [ -f ~/.maestro/sessions ]; then
  grep -vF "$DEV" ~/.maestro/sessions > ~/.maestro/sessions.tmp 2>/dev/null && mv ~/.maestro/sessions.tmp ~/.maestro/sessions || true
fi

# Clear any stale port-forward and start the demo app cold.
adb -s "$DEV" forward --remove-all >/dev/null 2>&1 || true
adb -s "$DEV" shell am force-stop "$APP_ID" >/dev/null 2>&1 || true

# On Xiaomi HyperOS (and Android 10+ gesture-nav in general) the system claims a ~20dp
# zone on the left/right screen edges for back gestures via a transparent overlay window
# (GestureStubLeft/Right). This overlay intercepts touches at x=0 before they reach the
# app, including UiAutomation-injected events — making Maestro's `edgeSwipe from LEFT`
# land in the system gesture handler instead of the demo app. systemGestureExclusionRects
# has no effect on this system-level overlay.
#
# Fix: if the device is in gesture-nav mode (navigation_mode=2), temporarily switch to
# 3-button nav (navigation_mode=0) for the duration of the flow. This disables the edge
# stub windows so left/right edge touches reach the app. We restore the original mode on
# exit regardless of pass/fail.
ORIG_NAV_MODE="$(adb -s "$DEV" shell settings get secure navigation_mode 2>/dev/null | tr -d '[:space:]')"
if [ "${ORIG_NAV_MODE}" = "2" ]; then
  adb -s "$DEV" shell settings put secure navigation_mode 0 >/dev/null 2>&1 || true
else
  ORIG_NAV_MODE=""
fi

# Keep the screen awake + woken for the whole run. On a real device an idle
# screen-off (HyperOS default screen_off_timeout is ~10 min) leaves launchApp
# resuming the activity against a BLACK display: `deviceInfo` stalls until its
# 120s gRPC deadline and every element search returns "not found". Verified by
# black failure screenshots + DEADLINE_EXCEEDED on the first flow of a suite
# whose device had been idle. `svc power stayon true` keeps the screen on while
# on USB power (the test condition) — left set, it is benign on a tethered device.
adb -s "$DEV" shell svc power stayon true >/dev/null 2>&1 || true
adb -s "$DEV" shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1 || true
adb -s "$DEV" shell wm dismiss-keyguard >/dev/null 2>&1 || true

# Background foreground-keeper: re-foreground the app whenever the ROM evicts it.
(
  for _ in $(seq 1 120); do
    fg="$(adb -s "$DEV" shell dumpsys activity activities 2>/dev/null \
          | grep -m1 -iE 'mResumedActivity' | grep -oF "$APP_ID")"
    [ -z "$fg" ] && adb -s "$DEV" shell monkey -p "$APP_ID" \
          -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
    sleep 0.8
  done
) >/dev/null 2>&1 &
KEEPER=$!
_restore_nav() {
  kill "$KEEPER" 2>/dev/null
  [ -n "${ORIG_NAV_MODE:-}" ] && adb -s "$DEV" shell settings put secure navigation_mode "$ORIG_NAV_MODE" >/dev/null 2>&1 || true
}
trap '_restore_nav' EXIT

sleep 0.5
# Use --no-reinstall-driver (NOT --reinstall-driver=false). The flag is a picocli
# `negatable=true` boolean: only the `--no-` form negates it. `--reinstall-driver=false`
# silently parses to TRUE, which uninstalls+reinstalls dev.mobile.maestro(.test) on EVERY
# run (slow + install-dialog churn). Verified on AKC7N18320011327: with the `=false`
# form the driver's lastUpdateTime advanced every run; with `--no-reinstall-driver` it does not.
RUNFLOW_LOG="$(mktemp /tmp/maestro-runflow.XXXXXX)"
maestro --device "$DEV" test --no-reinstall-driver "$@" "$FLOW" 2>&1 | tee "$RUNFLOW_LOG"
rc=${PIPESTATUS[0]}

# On HyperOS (and some other OEM ROMs) the driver occasionally fails to start up in
# time (AndroidDriverTimeoutException). Retry once ONLY for that specific failure
# signature. Genuine assertion failures must NOT retry.
if [ "$rc" -ne 0 ] && grep -qiE "DriverTimeout|did not start up|AndroidDriverTimeoutException" "$RUNFLOW_LOG"; then
  echo ">>> Driver startup timeout detected (rc=$rc); retrying..." >&2
  sleep 10
  maestro --device "$DEV" test --no-reinstall-driver "$@" "$FLOW"
  rc=$?
fi

rm -f "$RUNFLOW_LOG"
trap - EXIT
_restore_nav
exit $rc
