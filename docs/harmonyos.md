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

29 of 40 `Driver` interface methods are implemented, 4 are matched no-ops (same as
Android), and 7 are currently gaps. See the full matrix:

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
| Screen orientation | `setOrientation` (see below) |
| Screen recording | `maestro record --local` (requires uitest agent) |

## Deploying the uitest agent

`setOrientation` and screen recording (`maestro record`) talk to the HarmonyOS uitest daemon
(TCP port 8012), which requires a native agent at `/data/local/tmp/agent.so`. Deploy it with:

```sh
maestro harmony setup-agent          # interactive consent prompt
maestro harmony setup-agent --yes    # CI / non-interactive
```

The command downloads the [hmdriver2](https://github.com/codematrixer/hmdriver2) wheel from
PyPI **on your machine**, extracts the newest `uitest_agent_v*.so`, pushes it to the device,
restarts the daemon, and verifies port 8012. It is idempotent — re-running skips the push
when the device agent is already byte-identical (sha256).

**Maestro does not vendor or bundle the agent binary** (it derives from the HarmonyOS uitest
SDK and cannot ship in the Apache-2.0 tree). Alternative: DevEco Studio deploys the agent
automatically whenever you run a UI test from the IDE.

## Screen orientation

`setOrientation` is implemented via the HarmonyOS uitest daemon (TCP port 8012,
`Driver.setDisplayRotation`). It works when the device has the uitest agent deployed at
`/data/local/tmp/agent.so`.

If the agent is absent and the daemon cannot start, `setOrientation` raises an
`IllegalStateException` with an actionable message:

```
HarmonyOS uitest daemon did not start on port 8012 — the device needs the uitest agent
deployed. Run `maestro harmony setup-agent` to deploy it (or run a DevEco UI test once).
See docs/harmonyos.md.
```

**Orientation mapping:**

| Maestro `DeviceOrientation` | HarmonyOS `DisplayRotation` | Degrees |
|-----------------------------|-----------------------------|---------|
| `PORTRAIT`                  | `ROTATION_0` (0)            | 0°      |
| `LANDSCAPE_LEFT`            | `ROTATION_90` (1)           | 90° CW  |
| `UPSIDE_DOWN`               | `ROTATION_180` (2)          | 180°    |
| `LANDSCAPE_RIGHT`           | `ROTATION_270` (3)          | 270° CW |

**Note:** rotation only takes visible effect when the foreground app supports landscape
orientation (same caveat as Android per-activity orientation locks). Portrait-locked windows
such as the launcher will snap back even after a successful API call.

### Deferred features (GAPs)

The following capabilities require a privileged on-device agent that is not yet
implemented. They throw `UnsupportedOperationException` at runtime:

| Feature | Reason |
|---------|--------|
| `setPermissions` | No `hdc shell` permission-grant mechanism |
| `addMedia` | `/sdcard/` and `/storage/media/` are inaccessible via `hdc shell` |
| `setLocation` | No `hdc shell` GNSS-injection verb |
| `setAirplaneMode` / `isAirplaneModeEnabled` | Connectivity CLI not accessible |
| `setProxy` / `resetProxy` | No `settings put global http_proxy` on HarmonyOS |

These will be addressed in a future phase once a daemon/privileged-agent approach is
available.

## Screen recording and `maestro record`

`startScreenRecording` streams JPEG frames from the uitest daemon
(`Captures.startCaptureScreen`) and encodes them to H.264/mp4 on the host (~10 fps).
It requires the uitest agent (see "Deploying the uitest agent").

```sh
maestro --platform HarmonyOS record --local flow.yaml output.mp4
```

Use `--local`: the default remote renderer uploads frames to mobile.dev, which has no
HarmonyOS support.

## Maestro Cloud

`maestro cloud` is **not supported** for HarmonyOS — the mobile.dev device pool has no
HarmonyOS devices. Run flows locally (or on your own CI with a connected device) instead.

## e2e tests and CI

HarmonyOS e2e requires a real device connected via `hdc` — GitHub-hosted runners cannot
provide one, so there is no hosted CI job. The single entry point is:

```sh
e2e/run_harmony_e2e.sh                  # build CLI + run e2e flows
e2e/run_harmony_e2e.sh --device-tests   # also run :maestro-client:harmonyDeviceTest
```

When multiple devices are connected, set `MAESTRO_HARMONY_SERIAL=<serial>` to pick the
target. To wire this into CI, register a self-hosted runner (GitLab or GHA) on a machine
with the device attached and have the job call this script. On-device driver tests alone:
`./gradlew :maestro-client:harmonyDeviceTest` (skips gracefully when no device is connected).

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
| `setOrientation` / `record` fails with "uitest daemon did not start" | Run `maestro harmony setup-agent` to deploy the agent |
