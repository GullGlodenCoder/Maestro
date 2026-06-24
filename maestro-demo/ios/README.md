# Maestro Capability Demo — iOS

A native UIKit app that makes every interaction-class Maestro capability *visible*,
plus a Maestro end-to-end flow per capability (run command → assert a visible result
→ screenshot for evidence). It mirrors the Android demo (`../android/`) screen-for-screen
using the same cross-platform element-id convention `<capabilityKey>__<role>`.

## Architecture

- **`HomeViewController`** — a `UITableView` listing every capability (the list is also
  the scroll/pullToRefresh surface). Tapping a row pushes its screen onto a
  `UINavigationController` (clean back stack).
- **`BaseCapabilityViewController`** — shared chrome: title (`title__text`) + a content
  slot + a result label (`result__text`, the flow assertion point) + Reset
  (`reset__button`). Subclasses fill the slot via `setContent`, report via `setResult`,
  override `onReset`.
- **`CapabilityRegistry`** — the single source of truth for the home list (no manifest
  to edit, unlike Android).
- **`TrailCanvasView`** — reused gesture-trail canvas (Swipe).
- Element ids are set with `accessibilityIdentifier`; visible result text is what most
  flows assert on.

## Prerequisites

- **Xcode** + a booted iOS Simulator (default UDID baked into the scripts:
  `5F5FF6A7-3BB6-4E0E-A7D0-BEA57B0A3CC2` — override with `SIM=<udid>`).
- **XcodeGen** (`brew install xcodegen`) — the `.xcodeproj` is generated from
  `project.yml` and git-ignored.
- **Locally built Maestro 2.6.0** at `maestro-cli/build/install/maestro/bin/maestro`.
  The released 2.5.1 lacks `pinch`/`dragAndDrop`/`edgeSwipe`/etc. Build it with:
  ```bash
  ./gradlew :maestro-cli:installDist
  ```

## Build, install, run

```bash
# build the app + install on the simulator
bash maestro-demo/ios/build_install.sh                 # or: SIM=<udid> bash ...

# run one flow
maestro-cli/build/install/maestro/bin/maestro \
  --device 5F5FF6A7-3BB6-4E0E-A7D0-BEA57B0A3CC2 \
  test maestro-demo/flows/ios/tap.yaml

# run the whole suite (build + install + every flow + screenshot archive)
bash maestro-demo/flows/ios/run_all.sh
```

Screenshots land in `/tmp/maestro-demo-ios/`.

## Capability ↔ flow map

| Capability | Screen | Flow | Element ids |
|---|---|---|---|
| Tap | `TapViewController` | `tap.yaml` | `tap__button` |
| DoubleTap | `DoubleTapViewController` | `doubletap.yaml` | `dtap__area` |
| LongPress | `LongPressViewController` | `longpress.yaml` | `lp__area` |
| Swipe | `SwipeViewController` | `swipe.yaml` | `swipe__canvas` |
| Scroll | `ScrollViewController` | `scroll.yaml` | `scroll__list` |
| ScrollUntilVisible | `ScrollUntilVisibleViewController` | `scroll_until_visible.yaml` | `suv__list`, `suv__target` |
| Pinch | `PinchViewController` | `pinch.yaml` | `pinch__box` |
| DragAndDrop | `DragAndDropViewController` | `drag_and_drop.yaml` | `drag__source`, `drag__target` |
| EdgeSwipe | `EdgeSwipeViewController` | `edge_swipe.yaml` | `edge__canvas` |
| PullToRefresh | `PullToRefreshViewController` | `pull_to_refresh.yaml` | `pull__list` |
| SwipeRowAction | `SwipeRowActionViewController` | `swipe_row_action.yaml` | `row__item` |
| Input / Erase / Clipboard / HideKeyboard | `InputViewController` | `input_text.yaml`, `erase_text.yaml`, `clipboard.yaml`, `hide_keyboard.yaml` | `input__field`, `clip__source`, `clip__field`, `kb__state` |
| PressKey | `PressKeyViewController` | `press_key.yaml` | `key__field` |
| Back (nav stack) | `BackViewController` (+child) | `back.yaml` | `nav__deeper`, `nav__back` |
| AppLifecycle | `LifecycleViewController` | `app_lifecycle.yaml` | `life__counter` |
| OpenLink | `OpenLinkViewController` | `open_link.yaml` | `link__landing` |
| AssertVisible | `AssertVisibleViewController` | `assert_visible.yaml` | `vis__toggle`, `vis__target` |
| Wait | `WaitViewController` | `wait.yaml` | `wait__start`, `wait__done` |
| Device (Orientation/Location/…) | `DeviceStatusViewController` | `device_orientation.yaml`, `device_status.yaml` | `orient__state`, `loc__state`, `perm__state`, `air__state`, `proxy__state` |

## iOS-specific notes (differences from Android)

- **Anchored text matching.** In this Maestro build, `assertVisible: "text"` matches the
  element's *entire* text (not a substring). For prefix assertions use a trailing regex,
  e.g. `assertVisible: "Pinched.*"`.
- **`hideKeyboard` needs the software keyboard.** On the simulator with a connected
  hardware keyboard the SW keyboard never shows and `hideKeyboard` fails. Disable it
  (`defaults write com.apple.iphonesimulator ConnectHardwareKeyboard -bool false`,
  reboot the sim, keep Simulator.app open).
- **`back` is a no-op on iOS** (`IOSDriver.backPress` is empty). The Back demo exercises
  the nav stack with explicit push/pop buttons instead.
- **Airplane mode & proxy are not controllable on the iOS simulator** — the panel shows
  them as unsupported; only orientation and location are exercised in flows.
- **EdgeSwipe** uses a root-view pan + start-location edge detection and disables the nav
  pop gesture on-screen so a LEFT edge swipe is observable instead of popping.
- The `.xcodeproj` and `build/` are generated/ignored; `project.yml` is the source of truth.
