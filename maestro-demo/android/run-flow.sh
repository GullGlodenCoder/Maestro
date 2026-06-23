#!/usr/bin/env bash
# run-flow.sh <flow.yaml> [extra maestro args] — run a Maestro flow on the Huawei test
# device, working around an EMUI (EMUI 13 / Android 10) quirk on this hardware:
#
#   Maestro's `launchApp` issues a background activity start from the driver UID
#   (dev.mobile.maestro). EMUI's HwActivityTaskManagerServiceEx intercepts that start
#   (logcat: "shouldIntercept start, isNeedIntercept = true ... result: 102"), so the
#   app's Activity is created but NOT brought to the foreground — the launcher stays on
#   top. Maestro then asserts against the launcher window. (The launcher even has an icon
#   labelled "Maestro Capability Demo", which makes the first assert falsely pass while
#   the real screen content is missing.)
#
# Workaround: while Maestro runs, a background loop keeps the demo app in the foreground
# by re-launching it via `monkey ... LAUNCHER` whenever EMUI evicts it. The app itself is
# correct — verified by an independent `uiautomator dump` and by running the asserts with
# the app manually foregrounded (both pass). This is purely a device/Maestro launch-path
# workaround, analogous to install.sh's EMUI "继续安装" auto-confirm.
#
# Justified by the plan's Global Constraint (Huawei EMUI device handling). Usage:
#   bash maestro-demo/android/run-flow.sh maestro-demo/flows/00_home.yaml
set -uo pipefail
DEV="${DEV:-AKC7N18320011327}"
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
# Kill any stale driver processes so the driver can start fresh on port 7001.
# Note: the gRPC server lives in dev.mobile.maestro (NOT dev.mobile.maestro.test);
# force-stopping only .test leaves the old driver holding port 7001, causing the
# next am instrument to fail silently when it can't bind 7001.
adb -s "$DEV" shell am force-stop dev.mobile.maestro >/dev/null 2>&1 || true
adb -s "$DEV" shell am force-stop dev.mobile.maestro.test >/dev/null 2>&1 || true
# Wait for TCP sockets to fully close after force-stop: the gRPC connection
# teardown leaves the port in FIN_WAIT2/TIME_WAIT for several seconds. Without
# this wait, dadb.open("tcp:7001") fails even after the new driver starts because
# ADB daemon sees the stale socket. Poll until port 7001 is gone from tcp6, then
# add a 2s safety margin (up to 10s total).
PORT_CLEAR=0
for _ in $(seq 1 10); do
  COUNT=$(adb -s "$DEV" shell "cat /proc/net/tcp6 2>/dev/null | grep -c '1B59'" 2>/dev/null | tr -d '[:space:]')
  if [ "${COUNT:-1}" = "0" ]; then PORT_CLEAR=1; break; fi
  sleep 1
done
[ "$PORT_CLEAR" = "0" ] && echo "WARN: port 7001 still in tcp6 after 10s" >&2
sleep 2  # 2s safety margin after port clears

# Source the shared EMUI confirm helper (taps "继续安装|安装|继续|Install|Continue|INSTALL").
# shellcheck source=emui-confirm.sh
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck disable=SC1091
. "$SCRIPT_DIR/emui-confirm.sh"

# Background: auto-confirm EMUI "继续安装" dialogs that appear when Maestro
# installs/reinstalls its driver APK. Without this the driver install stalls.
(
  for _ in $(seq 1 120); do
    emui_confirm_once "$DEV" /sdcard/ui_keeper.xml
    sleep 1
  done
) >/dev/null 2>&1 &
INSTALLER=$!

# Background foreground-keeper: re-foreground the app whenever EMUI evicts it.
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
trap 'kill "$KEEPER" "$INSTALLER" 2>/dev/null' EXIT

sleep 0.5
# Use --no-reinstall-driver (NOT --reinstall-driver=false). The flag is a picocli
# `negatable=true` boolean: only the `--no-` form negates it. `--reinstall-driver=false`
# silently parses to TRUE, which uninstalls+reinstalls dev.mobile.maestro(.test) on EVERY
# run (slow + EMUI install-dialog churn). Verified on AKC7N18320011327: with the `=false`
# form the driver's lastUpdateTime advanced every run; with `--no-reinstall-driver` it does not.
#
# --driver-host-port 7001: 7001 is maestro's driver default; safe because we force-stop
# any prior driver above. Pin it so dadb can connect via ADB socket forwarding — EMUI
# blocks direct raw TCP connections to the device from a random OS-assigned port.
RUNFLOW_LOG="$(mktemp /tmp/maestro-runflow-XXXXXX.out)"
maestro --device "$DEV" test --no-reinstall-driver --driver-host-port 7001 "$@" "$FLOW" 2>&1 | tee "$RUNFLOW_LOG"
rc=${PIPESTATUS[0]}

# EMUI occasionally kills `am instrument` before port 7001 binds, causing
# AndroidDriverTimeoutException. Retry once ONLY for that specific failure signature,
# after a fresh kill + longer wait. Genuine assertion failures must NOT retry.
if [ "$rc" -ne 0 ] && grep -qiE "DriverTimeout|did not start up|AndroidDriverTimeoutException" "$RUNFLOW_LOG"; then
  echo ">>> Driver startup timeout detected (rc=$rc); retrying after fresh driver kill..." >&2
  adb -s "$DEV" shell am force-stop dev.mobile.maestro >/dev/null 2>&1 || true
  adb -s "$DEV" shell am force-stop dev.mobile.maestro.test >/dev/null 2>&1 || true
  sleep 10
  maestro --device "$DEV" test --no-reinstall-driver --driver-host-port 7001 "$@" "$FLOW"
  rc=$?
fi

rm -f "$RUNFLOW_LOG"
kill "$KEEPER" "$INSTALLER" 2>/dev/null
trap - EXIT
exit $rc
