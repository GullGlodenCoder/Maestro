# Maestro Capability Demo

A multi-platform demo app that **visualises Maestro's interaction capabilities** — one screen per capability, driven by end-to-end Maestro flows.

Platforms:
- **Android** — fully implemented (`maestro-demo/android/`, `maestro-demo/flows/`)
- **iOS** — parallel port in progress (`maestro-demo/ios/`, `maestro-demo/flows/ios/`)
- **HarmonyOS NEXT** — future work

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
  ios/                       iOS app (Swift/UIKit) — parallel port, in progress
    MaestroDemo/             Swift source
    build_install.sh         xcodegen + xcodebuild + xcrun simctl install
  flows/
    config.yaml              appId: dev.maestro.demo (Maestro workspace config)
    00_home.yaml             Smoke test: app installs, home list renders
    <capability>.yaml        One flow per capability
    run_all.sh               Batch runner — runs every flow via run-flow.sh
    ios/                     iOS-specific flows (mirrors android flows)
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

## iOS port (in progress)

A parallel iOS port lives in `maestro-demo/ios/` and `maestro-demo/flows/ios/`.

The iOS app is a UIKit/Swift translation of the same capability set, sharing the same flow files where possible (`appId: dev.maestro.demo`).

Build and install to a simulator:
```sh
# Requires xcodegen: brew install xcodegen
bash maestro-demo/ios/build_install.sh [SIM_UDID]
```

Run an iOS flow:
```sh
maestro test maestro-demo/flows/ios/<name>.yaml
```

Currently implemented iOS flows: `00_home`, `tap`, `doubletap`, `longpress`, `swipe`, `scroll`, `scroll_until_visible`, `pinch`, `drag_and_drop`, `edge_swipe`, `pull_to_refresh`, `swipe_row_action`, `input_text`, `erase_text`, `clipboard`, `hide_keyboard`.

---

## HarmonyOS NEXT (future)

A HarmonyOS port is planned, following the same capability structure. See `MEMORY.md` for the architecture outline. Harmony-specific considerations: `setLocation` uses a different mock provider, `pinch` uses HarmonyOS gesture events, and the uitest daemon requires a different driver provisioning flow.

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
