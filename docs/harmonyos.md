# HarmonyOS support

Maestro supports HarmonyOS (NEXT/API 12+) real devices via `hdc` (Huawei Device Connector),
the HarmonyOS equivalent of ADB.

## Prerequisites

1. **`hdc` on PATH** — install the HarmonyOS SDK or DevEco Studio and ensure `hdc version`
   succeeds in your terminal.

2. **Device in developer mode** — on the device:
   - Settings → About → tap the build number 7 times to unlock developer options.
   - Settings → Developer options → enable USB debugging.

3. **Device connected and authorised** — plug in the device and accept the "Trust this
   computer" prompt. Verify with:
   ```sh
   hdc list targets
   # Expected output: <serial>    Connected
   ```

4. **Java 17+** — required by the Maestro CLI (`java -version`).

## Installation

```sh
curl -fsSL "https://get.maestro.mobile.dev" | bash
```

## Usage

### Run a flow

```sh
maestro --platform HarmonyOS test flow.yaml
```

### Print the view hierarchy

```sh
maestro --platform HarmonyOS hierarchy
```

### Example flow

```yaml
appId: com.example.myapp
---
- launchApp:
    permissions: {}   # HarmonyOS: permission grant is a GAP — use {} to skip
- assertVisible: "Welcome"
- tapOn: "Get started"
- inputText: "hello"
- assertVisible: "hello"
```

> **Note on `permissions: {}`** — HarmonyOS has no `hdc`-accessible shell verb for
> granting runtime permissions. Passing `permissions: {}` is a deliberate no-op: the
> driver skips the grant step silently. A non-empty permissions map (e.g.
> `permissions: {camera: allow}`) will throw `UnsupportedOperationException` at
> runtime, surfacing the gap loudly. Bare `launchApp` (no `permissions` key) also
> works correctly — Orchestra defaults to `null` which skips the call entirely.

## Supported capabilities

27 of 40 `Driver` interface methods are implemented, 4 are matched no-ops (same as
Android), and 9 are currently gaps. See the full matrix:

[docs/superpowers/plans/harmony-capability-matrix.md](superpowers/plans/harmony-capability-matrix.md)

### Key implemented features

| Feature | Command |
|---------|---------|
| Launch / stop / clear app | `launchApp`, `stopApp`, `clearAppState` |
| Tap, long-press, swipe, scroll | `tapOn`, `longPressOn`, `swipe`, `scrollVertical` |
| Text input and erase | `inputText`, `eraseText` |
| Key events (Home, Back, …) | `pressKey`, `backPress` |
| View hierarchy | `assertVisible`, `assertNotVisible`, `hierarchy` |
| Screenshot | internal — used by `waitUntilVisible` and debug output |
| Open URL / deeplink | `openLink` |
| Keyboard detection | `isKeyboardVisible` / `hideKeyboard` |

### Deferred features (GAPs)

The following capabilities require a privileged on-device agent that is not yet
implemented. They throw `UnsupportedOperationException` at runtime:

| Feature | Reason |
|---------|--------|
| `setPermissions` | No `hdc shell` permission-grant mechanism |
| `addMedia` | `/sdcard/` and `/storage/media/` are inaccessible via `hdc shell` |
| `setLocation` | No `hdc shell` GNSS-injection verb |
| `setOrientation` | Requires uitest daemon; no CLI equivalent |
| `setAirplaneMode` / `isAirplaneModeEnabled` | Connectivity CLI not accessible |
| `setProxy` / `resetProxy` | No `settings put global http_proxy` on HarmonyOS |
| `startScreenRecording` | `uitest screenCap` produces stills only; no video recording |

These will be addressed in a future phase once a daemon/privileged-agent approach is
available.

## Device selection

If multiple devices are connected, specify the target serial:

```sh
maestro --platform HarmonyOS --device 56T0225315000402 test flow.yaml
```

## Troubleshooting

| Symptom | Fix |
|---------|-----|
| `hdc list targets` shows nothing | Replug USB, re-accept the trust prompt, check developer mode |
| `UnsupportedOperationException: setPermissions` | Your flow uses a non-empty `permissions` map — replace with `permissions: {}` to skip the grant step (HarmonyOS has no shell grant mechanism) |
| `uitest dumpLayout` returns empty JSON | Ensure the app is fully loaded; add a `- wait: 2000` before `assertVisible` |
| App not found (`aa start` fails) | Confirm the bundle name with `hdc shell bm dump -a` |
