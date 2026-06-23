#!/usr/bin/env bash
# install.sh <apk> — adb install on the connected device. On Huawei EMUI this auto-confirms
# the "继续安装" dialog; on devices that install silently (e.g. Xiaomi HyperOS) the confirm
# loop is a harmless no-op.
set -uo pipefail
# Auto-detect the single connected device; override with DEV=<serial> for multi-device.
DEV="${DEV:-$(adb devices | awk 'NR>1 && $2=="device"{print $1; exit}')}"
APK="${1:?usage: install.sh <apk>}"

# Source the shared EMUI confirm helper (taps "继续安装|安装|继续|Install|Continue|INSTALL").
# shellcheck source=emui-confirm.sh
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck disable=SC1091
. "$SCRIPT_DIR/emui-confirm.sh"

LOG="$(mktemp)"
# Best-effort: clear Xiaomi HyperOS packageinstaller_forbidden_app_list to avoid silent install blocks.
adb -s "$DEV" shell settings put secure packageinstaller_forbidden_app_list "[]" >/dev/null 2>&1 || true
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
