#!/usr/bin/env bash
# install.sh <apk> — adb install on the Huawei test device, auto-confirming EMUI "继续安装".
set -uo pipefail
DEV="${DEV:-AKC7N18320011327}"
APK="${1:?usage: install.sh <apk>}"
LOG="$(mktemp)"
adb -s "$DEV" install -r -t "$APK" >"$LOG" 2>&1 &
PID=$!
confirm_once() {
  adb -s "$DEV" shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || return 1
  adb -s "$DEV" pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1 || return 1
  python3 - <<'PY'
import re
xml=open('/tmp/ui.xml',encoding='utf-8',errors='ignore').read()
for n in re.findall(r'<node\b[^>]*>', xml):
    t=re.search(r'text="([^"]*)"',n)
    if t and t.group(1) in ("继续安装","安装","继续","Install","Continue","INSTALL"):
        b=re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n)
        if b:
            x=(int(b[1])+int(b[3]))//2; y=(int(b[2])+int(b[4]))//2
            print(x,y); break
PY
}
for _ in $(seq 1 90); do
  kill -0 "$PID" 2>/dev/null || break
  coords=$(confirm_once) || true
  [ -n "${coords:-}" ] && adb -s "$DEV" shell input tap $coords
  sleep 1
done
wait "$PID"; rc=$?
cat "$LOG"; rm -f "$LOG"
exit $rc
