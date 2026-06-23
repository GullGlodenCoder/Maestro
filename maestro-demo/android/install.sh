#!/usr/bin/env bash
# install.sh <apk> — adb install on the Huawei test device, auto-confirming EMUI "继续安装".
set -uo pipefail
DEV="${DEV:-AKC7N18320011327}"
APK="${1:?usage: install.sh <apk>}"

# Source the shared EMUI confirm helper (taps "继续安装|安装|继续|Install|Continue|INSTALL").
# shellcheck source=emui-confirm.sh
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck disable=SC1091
. "$SCRIPT_DIR/emui-confirm.sh"

LOG="$(mktemp)"
adb -s "$DEV" install -r -t "$APK" >"$LOG" 2>&1 &
PID=$!
for _ in $(seq 1 90); do
  kill -0 "$PID" 2>/dev/null || break
  emui_confirm_once "$DEV" /sdcard/ui.xml
  sleep 1
done
wait "$PID"; rc=$?
cat "$LOG"; rm -f "$LOG"
exit $rc
