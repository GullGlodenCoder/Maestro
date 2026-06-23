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

# Clear any stale port-forward and start the demo app cold.
adb -s "$DEV" forward --remove-all >/dev/null 2>&1 || true
adb -s "$DEV" shell am force-stop "$APP_ID" >/dev/null 2>&1 || true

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
trap 'kill "$KEEPER" 2>/dev/null' EXIT

sleep 0.5
# Use --no-reinstall-driver (NOT --reinstall-driver=false). The flag is a picocli
# `negatable=true` boolean: only the `--no-` form negates it. `--reinstall-driver=false`
# silently parses to TRUE, which uninstalls+reinstalls dev.mobile.maestro(.test) on EVERY
# run (slow + EMUI install-dialog churn). Verified on AKC7N18320011327: with the `=false`
# form the driver's lastUpdateTime advanced every run; with `--no-reinstall-driver` it does not.
maestro --device "$DEV" test --no-reinstall-driver "$@" "$FLOW"
rc=$?

kill "$KEEPER" 2>/dev/null
trap - EXIT
exit $rc
