#!/usr/bin/env bash
# emui-confirm.sh — shared EMUI "继续安装" auto-confirm helper.
# Source this file, then call: emui_confirm_once <DEV> [tmpxml]
# <DEV>   : adb device serial
# [tmpxml]: path on device sdcard for the UI dump (default: /sdcard/ui_confirm.xml)
#
# Taps "继续安装|安装|继续|Install|Continue|INSTALL" buttons once if visible.
# Returns 0 always (best-effort; caller loops).

emui_confirm_once() {
  local dev="${1:?emui_confirm_once requires DEV serial}"
  local device_xml="${2:-/sdcard/ui_confirm.xml}"
  local local_xml
  local_xml="$(mktemp /tmp/ui_confirm_XXXXXX.xml)"

  adb -s "$dev" shell uiautomator dump "$device_xml" >/dev/null 2>&1 || { rm -f "$local_xml"; return 0; }
  adb -s "$dev" pull "$device_xml" "$local_xml" >/dev/null 2>&1 || { rm -f "$local_xml"; return 0; }

  python3 - "$dev" <<PY 2>/dev/null
import re, subprocess, sys
dev = sys.argv[1]
try:
    xml = open('${local_xml}', encoding='utf-8', errors='ignore').read()
except Exception:
    exit(0)
for n in re.findall(r'<node\b[^>]*>', xml):
    t = re.search(r'text="([^"]*)"', n)
    if t and t.group(1) in ("继续安装","安装","继续","Install","Continue","INSTALL"):
        b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
        if b:
            x = (int(b.group(1)) + int(b.group(3))) // 2
            y = (int(b.group(2)) + int(b.group(4))) // 2
            subprocess.run(['adb', '-s', dev, 'shell', 'input', 'tap', str(x), str(y)],
                           capture_output=True, timeout=5)
            break
PY

  rm -f "$local_xml"
  return 0
}
