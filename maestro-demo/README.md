# Maestro Capability Demo

A multi-platform demo app that **visualises Maestro's interaction capabilities** — one screen per capability, driven by end-to-end Maestro flows.

Platforms:
- **Android** — fully implemented (`maestro-demo/android/`, `maestro-demo/flows/`)
- **iOS** — full UIKit/Swift port, simulator-verified 24/24 (`maestro-demo/ios/`, `maestro-demo/flows/ios/`)
- **HarmonyOS NEXT** — implemented (ArkTS/ArkUI HAP, `maestro-demo/harmony/`, `maestro-demo/flows/harmony/`)

---

## What this is

Each capability (tap, swipe, pinch, device orientation, …) has:
1. A dedicated **screen** in the demo app.  Every interactive element is tagged with an id following the `<key>__<role>` convention (e.g. `tap__button`, `drag__source`, `air__state`) so flows can target them precisely.
2. A **Maestro flow** (`maestro-demo/flows/<name>.yaml`) that navigates to the screen, exercises the capability, asserts the visible outcome, and captures a screenshot to `/tmp/maestro-demo/`.

The home screen lists every registered capability; `00_home.yaml` is the smoke test that asserts the app is installed and the list renders.

---

## Architecture

```
maestro-demo/
  android/                   Android app (Kotlin/Views)
    app/src/.../
      CapabilityRegistry.kt  Central list of all capabilities → home screen
      BaseCapabilityActivity.kt  shared chrome (title bar, reset button, content area)
      ui/<Name>Activity.kt   one Activity per capability screen
    run-flow.sh              Single-flow runner (use this, NOT plain `maestro`)
    install.sh               adb install + EMUI auto-confirm
    install-driver.sh        One-time driver provisioning via adb (not maestro's internal install)
    emui-confirm.sh          Shared EMUI "继续安装" auto-confirm helper
  ios/                       iOS app (Swift/UIKit) — full port, simulator-verified
    MaestroDemo/             Swift source
    build_install.sh         xcodegen + xcodebuild + xcrun simctl install
  harmony/                   HarmonyOS NEXT app (ArkTS/ArkUI HAP)
    entry/src/main/ets/
      common/Capability.ets       Central list of all capabilities → home grid
      common/CapabilityScaffold.ets  shared chrome (title/result/reset slots)
      pages/<Name>Page.ets        one @Entry page per capability screen
    build.sh                 hvigor assembleHap (signed) — bundled hvigor, not ./hvigorw
    install.sh               hdc install onto the device
  flows/
    config.yaml              appId: dev.maestro.demo (Maestro workspace config)
    00_home.yaml             Smoke test: app installs, home list renders
    <capability>.yaml        One flow per capability
    run_all.sh               Batch runner — runs every flow via run-flow.sh
    ios/                     iOS-specific flows (mirrors android flows; + run_all.sh)
    harmony/                 HarmonyOS-specific flows (+ run-flow.sh / run_all.sh)
```

---

## Prerequisites

### 1. Build the local Maestro 2.6.0 CLI (required)

The publicly released Maestro 2.5.1 is missing several commands used by these flows (`pinch`, `dragAndDrop`, `edgeSwipe`, `swipeRowAction`).  You **must** build the local v2.6.0 from source:

```sh
./gradlew :maestro-cli:installDist
```

The runner (`run-flow.sh` and `run_all.sh`) automatically prefer the local build at
`maestro-cli/build/install/maestro/bin/maestro`.  If it is not found, you get a clear warning and gesture flows will fail.

### 2. One-time per device: provision the Maestro driver

Maestro's own dadb-based driver install fails on HyperOS and some EMUI builds with
`INSTALL_FAILED_USER_RESTRICTED`. Provision it once with `adb install` instead:

```sh
bash maestro-demo/android/install-driver.sh
```

This installs `dev.mobile.maestro` (gRPC driver) and `dev.mobile.maestro.test` (instrumentation) via `adb install -r -t`.  The CLI must already be built (step 1 above) because the APKs live in `maestro-client/build/resources/main/`.

After this one-time step, **never let Maestro reinstall the driver itself** — always use `run-flow.sh`, which passes `--no-reinstall-driver`.

---

## Build and install the demo app (Android)

```sh
cd maestro-demo/android
./gradlew :app:assembleDebug
cd ../..
bash maestro-demo/android/install.sh \
  maestro-demo/android/app/build/outputs/apk/debug/app-debug.apk
```

`install.sh` clears the Xiaomi HyperOS `packageinstaller_forbidden_app_list` (silent install blocker) and auto-confirms the Huawei EMUI "继续安装" dialog if it appears.

---

## Running flows

### Run a single flow

```sh
bash maestro-demo/android/run-flow.sh maestro-demo/flows/<name>.yaml
```

**Always use `run-flow.sh` — never invoke `maestro` directly** for these flows.  The script handles:

- **Foregrounding keeper**: on aggressive OEM ROMs (Huawei EMUI 13, Xiaomi HyperOS / Android 16) `launchApp` starts the Activity in the background; the launcher stays on top and Maestro asserts against it.  A background loop re-foregrounds the demo app for the duration of the flow.
- **`--no-reinstall-driver`**: NOT `--reinstall-driver=false`. The flag is a picocli `negatable=true` boolean; `=false` silently parses to `true` (reinstalls the driver every run, causing install dialogs and 30-second delays). Only `--no-reinstall-driver` correctly disables reinstall.
- **Local 2.6.0 CLI**: automatically uses `maestro-cli/build/install/maestro/bin/maestro`.
- **Nav-mode switch for edge_swipe**: on gesture-navigation devices (navigation_mode=2), `GestureStubLeft/Right` overlay windows intercept left-edge touches before they reach the app. The runner temporarily switches to 3-button nav for the duration of the flow, then restores it.
- **Driver timeout retry**: if an `AndroidDriverTimeoutException` occurs, retries once (HyperOS-specific startup latency).

Device is auto-detected (`adb devices`).  Override with `DEV=<serial> bash run-flow.sh ...`.

### Run all flows

```sh
bash maestro-demo/flows/run_all.sh
```

Runs every flow in order (00_home first, then alphabetical), prints per-flow `[PASS]`/`[FAIL]`, and exits non-zero with `FAILED: N` if any failed.  A single flow's failure does not abort the rest.

---

## Device notes and HyperOS gotchas

These are hard-won findings from real-device testing on Xiaomi 0C05BC8001A00540 (HyperOS / Android 16) and Huawei AKC7N18320011327 (EMUI 13).

| Issue | Root cause | Workaround |
|-------|-----------|------------|
| App stays backgrounded after `launchApp` | OEM ROM (EMUI/HyperOS) intercepts background activity starts | Foregrounding keeper loop in `run-flow.sh` |
| `--reinstall-driver=false` reinstalls anyway | picocli negatable boolean: only `--no-` prefix negates | Use `--no-reinstall-driver` (enforced by `run-flow.sh`) |
| Driver install fails with `INSTALL_FAILED_USER_RESTRICTED` | HyperOS restricts dadb-initiated installs | One-time `install-driver.sh` via `adb install` |
| `adb install` silently blocked on Xiaomi | `packageinstaller_forbidden_app_list` blocks non-store installs | `install.sh` clears that setting first |
| `edgeSwipe from LEFT` lands in system gesture handler | `GestureStubLeft/Right` overlay intercepts x=0 touches | Nav-mode temporarily switched to 3-button in `run-flow.sh` |
| `setLocation` assert absent in `device_status.yaml` | UiAutomator2 hierarchy on HyperOS/Android 16 does not reflect LocationManager mock callback updates in the snapshot window | Documented carve-out; `setLocation` is exercised but not asserted; airplane mode assertion covers the screen |
| `device_orientation` may be intermittently flaky | HyperOS auto-rotate re-enable race | Re-run once; flow is otherwise stable |

---

## Capability ↔ flow table

All 24 flows map to 19 registered capabilities (some capabilities share a screen; clipboard/erase_text/hide_keyboard/input_text share the Input screen; device_orientation and device_status share the Device screen).

| # | Capability | Home label | Screen key | Key element ids | Flow file | Notes |
|---|-----------|-----------|-----------|----------------|-----------|-------|
| 1 | Tap | Tap | `tap` | `tap__button`, `tap__count` | `tap.yaml` | |
| 2 | DoubleTap | DoubleTap | `doubletap` | `dtap__area`, `dtap__count` | `doubletap.yaml` | |
| 3 | LongPress | LongPress | `longpress` | `lp__area`, `lp__state` | `longpress.yaml` | |
| 4 | Swipe | Swipe | `swipe` | `swipe__area`, `swipe__state` | `swipe.yaml` | |
| 5 | Scroll | Scroll | `scroll` | `scroll__list` | `scroll.yaml` | |
| 6 | ScrollUntilVisible | ScrollUntilVisible | `scrolluntilvisible` | `suv__list`, `suv__target` | `scroll_until_visible.yaml` | |
| 7 | Pinch | Pinch | `pinch` | `pinch__box`, `pinch__state` | `pinch.yaml` | Requires local 2.6.0 |
| 8 | DragAndDrop | DragAndDrop | `draganddrop` | `drag__source`, `drag__target`, `drag__state` | `drag_and_drop.yaml` | Requires local 2.6.0 |
| 9 | EdgeSwipe | EdgeSwipe | `edgeswipe` | `edge__area`, `edge__state` | `edge_swipe.yaml` | Requires local 2.6.0; nav-mode switch |
| 10 | PullToRefresh | PullToRefresh | `pulltorefresh` | `pull__list`, `pull__count` | `pull_to_refresh.yaml` | |
| 11 | SwipeRowAction | SwipeRowAction | `swiperowaction` | `row__item`, `row__action` | `swipe_row_action.yaml` | |
| 12 | Input (inputText) | Input | `input` | `input__field`, `input__echo` | `input_text.yaml` | |
| 12a | Input (eraseText) | Input | `input` | `input__field`, `input__echo` | `erase_text.yaml` | Shares Input screen |
| 12b | Input (clipboard) | Input | `input` | `input__field`, `clip__field`, `clip__echo` | `clipboard.yaml` | Shares Input screen |
| 12c | Input (hideKeyboard) | Input | `input` | `input__field`, `kb__state` | `hide_keyboard.yaml` | Shares Input screen |
| 13 | PressKey | PressKey | `presskey` | `key__field`, `key__last` | `press_key.yaml` | |
| 14 | Back (navigation) | Back | `back` | `nav__depth`, `nav__go_child` | `back.yaml` | |
| 15 | AppLifecycle | AppLifecycle | `lifecycle` | `result__text` | `app_lifecycle.yaml` | Uses `clearState: true` |
| 16 | OpenLink (deep link) | OpenLink | `openlink` | `link__landing` → `result__text` | `open_link.yaml` | |
| 17 | AssertVisible | AssertVisible | `assertvisible` | `vis__target`, `vis__toggle` | `assert_visible.yaml` | Also tests `assertNotVisible` |
| 18 | Wait | Wait | `wait` | `wait__start`, `wait__done` | `wait.yaml` | Uses `extendedWaitUntil` |
| 19 | Device (status) | Device | `device` | `orient__state`, `loc__state`, `air__state`, `perm__state`, `proxy__state` | `device_status.yaml` | `setLocation` assert omitted (HyperOS carve-out); airplane mode asserted |
| 19a | Device (orientation) | Device | `device` | `orient__state` | `device_orientation.yaml` | Shares Device screen; intermittently flaky on HyperOS |
| — | Home smoke | — | — | — | `00_home.yaml` | Asserts app installed and list renders |

---

## Screenshots

Each flow ends with `takeScreenshot: /tmp/maestro-demo/<name>`.  After a full run:

```sh
ls /tmp/maestro-demo/*.png
```

Files created:
`00_home.png`, `app_lifecycle.png`, `assert.png`, `back.png`, `clipboard.png`,
`drag.png`, `edge.png`, `erase_text.png`, `hide_keyboard.png`, `input.png`,
`longpress.png`, `open_link.png`, `orientation.png`, `pinch.png`, `press_key.png`,
`pull.png`, `row.png`, `scroll.png`, `suv.png`, `swipe.png`, `tap.png`,
`wait.png`, `device_status.png`, `doubletap.png`

---

## iOS

A full iOS port lives in `maestro-demo/ios/` — a UIKit/Swift app (`appId: dev.maestro.demo`) with flows in `maestro-demo/flows/ios/`. It mirrors the Android/HarmonyOS capability set: the same `<key>__<role>` id convention, 19 capability screens registered in `CapabilityRegistry.swift`, a shared `BaseCapabilityViewController` (title / result / reset chrome), and a scrollable home list.

**Verified on the simulator — iPhone 16 Pro, iOS 18.3 — all 24 flows green** (`PASS=24 FAIL=0`) via the locally built Maestro 2.6.0. Because iOS drives `simctl`, the four capabilities that are degraded on HarmonyOS all pass here: `pinch`, `edge_swipe`, `device_orientation`, and `device_status`. (On iOS `device_status` asserts `setLocation` only — airplane mode / proxy / permissions are not exercised, unlike the Android flow.)

> Real-device execution is a separate path and not yet covered by this suite; the numbers above are simulator-only.

### Prerequisites

1. **xcodegen** — `brew install xcodegen` (regenerates the Xcode project from `project.yml`).
2. **The local Maestro 2.6.0 CLI** (the released 2.5.1 lacks `pinch`/`dragAndDrop`/`edgeSwipe`/`swipeRowAction`): `./gradlew :maestro-cli:installDist`. The runner auto-prefers `maestro-cli/build/install/maestro/bin/maestro`.
3. A booted iOS simulator with **Simulator.app open** — XCUITest needs a UI host.

### Build / install / run

```sh
# Regenerate the project, build for the simulator, and install.
bash maestro-demo/ios/build_install.sh [SIM_UDID]

# Full suite: build + install + every flow + pass/fail summary.
bash maestro-demo/flows/ios/run_all.sh
SIM=<udid> bash maestro-demo/flows/ios/run_all.sh    # override simulator

# A single flow, with the local 2.6.0 CLI.
maestro-cli/build/install/maestro/bin/maestro --device <sim-udid> test maestro-demo/flows/ios/<name>.yaml
```

Screenshots land in `/tmp/maestro-demo-ios/`.

> **hideKeyboard gotcha:** the flow needs the simulator's *software* keyboard. If `hide_keyboard` fails, disable the connected hardware keyboard — `defaults write com.apple.iphonesimulator ConnectHardwareKeyboard -bool false` (or Simulator ▸ I/O ▸ Keyboard) — then reboot the simulator, keeping Simulator.app open.

### Implemented iOS flows

All 24 (mirrors Android): `00_home`, `tap`, `doubletap`, `longpress`, `swipe`, `scroll`, `scroll_until_visible`, `pinch`, `drag_and_drop`, `edge_swipe`, `pull_to_refresh`, `swipe_row_action`, `input_text`, `erase_text`, `clipboard`, `hide_keyboard`, `press_key`, `back`, `app_lifecycle`, `open_link`, `assert_visible`, `wait`, `device_status`, `device_orientation`.

---

## HarmonyOS NEXT

A full HarmonyOS NEXT port lives in `maestro-demo/harmony/` — an ArkTS/ArkUI **HAP** (bundleName `dev.maestro.demo`) with flows in `maestro-demo/flows/harmony/`. It mirrors the Android/iOS capability set: the same `<key>__<role>` id convention, one `@Entry` page per capability, a shared `CapabilityScaffold` component (`title__text` / `result__text` / `reset__button`), and a 2-column home grid driven by `CAPABILITIES` in `entry/src/main/ets/common/Capability.ets`.

Verified on a real device — **HED-AL00, HarmonyOS NEXT 6.1 (API 23)** — through the in-repo Maestro HarmonyOS driver (`maestro --platform HarmonyOS`).

### Prerequisites

1. **DevEco Studio** (6.0.1 here) with the HarmonyOS SDK — provides `hvigor`, `hdc`, `ohpm`, and signing.
2. **A signed debug profile for `dev.maestro.demo`.** HarmonyOS NEXT enforces signing, and a fresh bundle needs a Huawei-issued debug provisioning profile (bundle-specific + device-whitelisted). Open `maestro-demo/harmony/` in DevEco once and turn on **File → Project Structure → Signing Configs → Automatic signing** — that registers the device and writes `signingConfigs` into `build-profile.json5`. CLI builds re-sign automatically thereafter.
3. **The local Maestro 2.6.0 CLI** (the released 2.5.1 has neither `--platform HarmonyOS` nor several gesture commands): `./gradlew :maestro-cli:installDist`. The runner scripts auto-prefer `maestro-cli/build/install/maestro/bin/maestro`.
4. A HarmonyOS device on `hdc list targets`.

### Build / install / run

```sh
# Build the signed HAP. Uses DevEco's bundled hvigor directly — the generated
# ./hvigorw wrapper mis-resolves the hvigor symlink for a project nested inside
# another git repo; build.sh documents and works around it.
bash maestro-demo/harmony/build.sh
bash maestro-demo/harmony/install.sh            # hdc install onto the device

bash maestro-demo/flows/harmony/run-flow.sh tap.yaml   # one flow
bash maestro-demo/flows/harmony/run_all.sh             # all flows + summary
```

Screenshots and per-flow logs land in `/tmp/maestro-demo-harmony/`.

### Capability ↔ flow table (HarmonyOS)

24 flows over 19 capability screens. Most exercise the capability end-to-end; four are **degraded** (the command isn't deliverable on HarmonyOS — the flow documents the platform behaviour and asserts a note, mirroring the Android plan's `§7` degradation guidance).

| Flow | Screen | Status |
|------|--------|--------|
| `00_home` | home grid | smoke — asserts all 19 entries render |
| `tap` / `doubletap` / `longpress` | Tap / DoubleTap / LongPress | ✅ |
| `swipe` / `scroll` / `scroll_until_visible` | Swipe / Scroll / ScrollUntilVisible | ✅ (`scroll_until_visible` tuned `speed: 30` + settle) |
| `drag_and_drop` | DragAndDrop | ✅ (single-pointer drag) |
| `pull_to_refresh` / `swipe_row_action` | PullToRefresh / SwipeRowAction | ✅ |
| `input_text` / `erase_text` / `clipboard` / `hide_keyboard` | Input | ✅ |
| `press_key` / `back` / `app_lifecycle` / `open_link` | PressKey / Back / AppLifecycle / OpenLink | ✅ (`open_link` via `maestrodemo://` scheme) |
| `assert_visible` / `wait` | AssertVisible / Wait | ✅ |
| `pinch` | Pinch | ⚠️ degraded — driver rejects 2-pointer gestures |
| `edge_swipe` | EdgeSwipe | ⚠️ degraded — system consumes edge-origin touches |
| `device_orientation` | Device | ⚠️ degraded — `setOrientation` needs the uitest daemon (see below) |
| `device_status` | Device | ⚠️ degraded — `setLocation`/`setAirplaneMode`/`setProxy`/`setPermissions` throw |

### HarmonyOS gaps & findings

- **pinch** — Maestro's `pinch` is a 2-pointer `performGesture`; the reachable uitest input layer is single-pointer, so the driver throws. Manual pinch-to-zoom still works on device.
- **edgeSwipe** — edge-origin swipes (Maestro starts at `x=0`) are consumed by the HarmonyOS system gesture layer and never reach the app. In-app detection works for non-edge swipes.
- **setOrientation** — implemented, but it drives the uitest daemon (`agent.so` on TCP 8012). On this device the daemon won't bind 8012 even after `maestro harmony setup-agent` deployed the compatible 149 KB hmdriver2 agent (HarmonyOS wants a DevEco UI-test run to initialise it), and a `setOrientation` call then blocks — so `device_orientation` asserts the live orientation instead of rotating.
- **setLocation / setAirplaneMode / setProxy / setPermissions** — throw on the driver (no reachable CLI mechanism); `device_status` documents them.
- **`assertVisible` matches the full text** (anchored regex), not a substring — assert complete strings or by `id`.
- **`scrollUntilVisible`** needs `speed: 30` + `waitToSettleTimeoutMs`: uitest's swipe granularity is coarse (~6 items/step) and overshoots a narrow target at the default speed.
- **The soft keyboard covers `result__text`** (it sits at the scaffold bottom); input/key flows assert the in-content echo element instead.
- **Device flakiness** — long back-to-back runs occasionally hiccup (empty/hung uitest output); `run_all.sh` retries a failed flow once.

---

## Element ID convention

All interactive and state-display elements follow `<capability_key>__<role>`:

- `__button` / `__area` — the primary tap/gesture target
- `__state` / `__echo` / `__count` / `__last` — the result display
- `__field` — an input field
- `__toggle` — a visibility toggle
- `__target` — the assertion target element
- `__source` / `__target` — drag source and drop zone
- `__list` — a scrollable container
- `__done` — async completion indicator

This convention makes flows self-documenting and survives layout refactors.
