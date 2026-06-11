# HarmonyOS Driver — Capability Matrix (P9)

All ~40 `maestro.Driver` interface methods. Three statuses:

- **IMPLEMENTED** — working on HarmonyOS (verified or matched-behaviour).
- **MATCHED-NOOP** — HarmonyOS intentionally mirrors the Android driver's no-op (not a gap).
- **GAP** — no hdc-shell mechanism exists; method throws `UnsupportedOperationException`.

| Method | Android behaviour | HarmonyOS status | Evidence / gap reason |
|---|---|---|---|
| `name()` | Returns device name string | IMPLEMENTED | P2 — returns `"HarmonyOS Driver (<serial>)"` |
| `open()` | Verifies device connected | IMPLEMENTED | P2 — checks `hdc list targets`, sets `open=true` |
| `close()` | Tears down connection | IMPLEMENTED | P2 — sets `open=false` |
| `isShutdown()` | Returns `!open` | IMPLEMENTED | P2 — `return !open` |
| `capabilities()` | Returns capability list | IMPLEMENTED | P2 — returns `[FAST_HIERARCHY]` |
| `deviceInfo()` | Returns platform/dimensions | IMPLEMENTED | P3 — parses root bounds from `uitest dumpLayout` |
| `contentDescriptor()` | Returns UI tree | IMPLEMENTED | P3 — `uitest dumpLayout` + `HarmonyHierarchyParser`; L3: `contentDescriptor returns non-empty tree with bounds on real device` |
| `takeScreenshot()` | Captures PNG | IMPLEMENTED | P3 — `uitest screenCap`; L3: `takeScreenshot writes PNG magic bytes on real device` |
| `tap()` | Taps point | IMPLEMENTED | P5 — `uitest uiInput click <x> <y>` |
| `longPress()` | Long-presses point | IMPLEMENTED | P5 — `uitest uiInput longClick <x> <y>` |
| `swipe(start, end, durationMs)` | Swipes between points | IMPLEMENTED | P5 — `uitest uiInput swipe` + velocity calc |
| `swipe(SwipeDirection, durationMs)` | Directional swipe | IMPLEMENTED | P5 — computes start/end from device dimensions |
| `swipe(elementPoint, direction, durationMs)` | Swipe from element | IMPLEMENTED | P5 — computes end from element + direction |
| `scrollVertical()` | Scrolls vertically | IMPLEMENTED | P5 — delegates to `swipe(SwipeDirection.UP, 400)` |
| `inputText()` | Types text | IMPLEMENTED | P5 — `uitest uiInput text <text>` with shell quoting; L3: `inputText hello world round-trip proves shell escaping on real device` |
| `eraseText()` | Erases N chars | IMPLEMENTED | P5 — sends N × `keyEvent BACKSPACE` |
| `pressKey()` | Presses key code | IMPLEMENTED | P5 — `HarmonyKeyMap.map()` + `uitest uiInput keyEvent` |
| `backPress()` | Presses Back | IMPLEMENTED | P5 — `uitest uiInput keyEvent Back` |
| `isKeyboardVisible()` | Substring-matches IME id in hierarchy | IMPLEMENTED | P7 — `uitest dumpLayout -i` per-window dump; checks `"com.huawei.hmos.inputmethod"` substring; L3: `isKeyboardVisible returns true when keyboard shown false when dismissed on real device` (11.638 s, PASSED, true→false read-back) |
| `waitUntilScreenIsStatic()` | Screenshot diff loop | IMPLEMENTED | P5 — `ScreenshotUtils.waitUntilScreenIsStatic` |
| `waitForAppToSettle()` | Waits for UI stability | IMPLEMENTED | P5 — `ScreenshotUtils.waitForAppToSettle` |
| `launchApp()` | Starts app | IMPLEMENTED | P6 — `aa start -b <bundle> -a <ability> -m <module>`; L3: `launchApp settings brings settings UI to foreground on real device` |
| `stopApp()` | Force-stops app | IMPLEMENTED | P6 — `aa force-stop <bundle>`; L3: `stopApp settings removes app from foreground on real device` |
| `killApp()` | Kills app process | IMPLEMENTED | P6 — `aa force-stop <bundle>` (closest HarmonyOS equivalent to `am kill`) |
| `clearAppState()` | Clears app data/cache | IMPLEMENTED | P6 — `bm clean -n <bundle> -d` + `-c`; L3: `clearAppState settings does not throw and app remains launchable on real device` |
| `openLink()` | Opens URI | IMPLEMENTED | P6 — `aa start -U <uri>`; L3: `openLink huawei dot com brings browser to foreground on real device` |
| `hideKeyboard()` | Dismisses keyboard | IMPLEMENTED | P6 — `uitest uiInput keyEvent Back` |
| `isUnicodeInputSupported()` | Returns true on Android | MATCHED-NOOP | P2 — returns `false`; HarmonyOS uitest text input does not support full Unicode injection |
| `clearKeychain()` | No-op on Android too | MATCHED-NOOP | P2 — no-op; HarmonyOS has no shared keychain equivalent, matches Android driver behaviour |
| `setAndroidChromeDevToolsEnabled()` | Android-specific override | MATCHED-NOOP | Driver default `= Unit`; HarmonyOS has no Chrome DevTools — default no-op is correct |
| `queryOnDeviceElements()` | Returns empty list by default | MATCHED-NOOP | Driver default `return listOf()`; no HarmonyOS on-device element query API |
| `setPermissions()` | Grants runtime permission via `pm grant` | GAP | P6 — no `hdc shell` grant mechanism; `atm dump` is read-only; requires privileged on-device agent |
| `addMedia()` | Injects file via `adb push` + media scanner | GAP | P6 — `mediatool` is read/delete/query only; `/storage/media/` and `/sdcard/` are inaccessible (Permission denied); no `am broadcast` on HarmonyOS |
| `setLocation()` | Mock GPS via `appops` + location provider | GAP | P7 — no `hdc shell` verb to inject GNSS location; requires privileged system API |
| `setOrientation()` | Rotates display via `wm rotation` | IMPLEMENTED (conditional) | P9 — `UiTestDaemonClient.setDisplayRotation` over TCP 8012; requires device-deployed uitest agent (`/data/local/tmp/agent.so` — DevEco deploys it automatically or `maestro harmony setup-agent`); without agent throws `IllegalStateException` with actionable message; rotation only takes visual effect in landscape-capable foreground apps (same caveat as Android per-activity locks) |
| `setAirplaneMode()` | Toggles via `cmd connectivity` or `svc wifi` | GAP | P7 — no connectivity CLI accessible via `hdc shell` |
| `isAirplaneModeEnabled()` | Reads airplane mode state | GAP | P7 — same connectivity CLI constraint as `setAirplaneMode` |
| `setProxy()` | Sets proxy via `settings put global http_proxy` | GAP | P7 — no `settings put` proxy verb on HarmonyOS |
| `resetProxy()` | Clears proxy | GAP | P7 — same constraint as `setProxy` |
| `startScreenRecording()` | Starts `screenrecord` shell process | IMPLEMENTED (conditional) | B5 — daemon `Captures.startCaptureScreen` JPEG stream + jcodec mp4 encode; requires device-deployed uitest agent (`maestro harmony setup-agent`); L3: `startScreenRecording produces an mp4 with frames on real device` |

## Summary

**29 implemented / 4 matched-noop / 7 gaps out of 40 Driver methods.**

### Implemented (29)
name, open, close, isShutdown, capabilities, deviceInfo, contentDescriptor, takeScreenshot,
tap, longPress, swipe×3, scrollVertical, inputText, eraseText, pressKey, backPress,
isKeyboardVisible, waitUntilScreenIsStatic, waitForAppToSettle, launchApp, stopApp,
killApp, clearAppState, openLink, hideKeyboard,
setOrientation (conditional — requires device-deployed uitest agent; see docs/harmonyos.md),
startScreenRecording (conditional — requires device-deployed uitest agent; `maestro harmony setup-agent`).

### Matched-noop (4)
isUnicodeInputSupported (returns false), clearKeychain (no-op), setAndroidChromeDevToolsEnabled
(Driver default), queryOnDeviceElements (Driver default).

### Gaps (7)
setPermissions (P6), addMedia (P6), setLocation (P7),
setAirplaneMode (P7), isAirplaneModeEnabled (P7), setProxy (P7), resetProxy (P7).
