# Multi-touch Gesture Primitive + First-Batch Composites — Design (Android vertical slice)

Status: approved (design) · 2026-06-17
Scope: design doc + a working Android vertical slice (Layer 0 primitive + 5 composites + FakeDriver unit tests). Other platforms (iOS/Harmony/Web) are out of scope for this slice.

## 1. Goal & rationale

Extend Maestro's input primitives to support multi-touch and richer gestures, **without** bloating the `Driver` interface with one method per gesture. The design follows Maestro's existing layering philosophy ("`tap(point)` is a driver primitive; `tapOn(text)` is host-level"):

- **One irreducible primitive sinks into `Driver`**: replay N timed pointer paths.
- **All named gestures rise into the host layer** as pure geometry computed from element/screen bounds — written once, reused across every platform that implements the one primitive.

Adding a new gesture later = write one geometry function in host code; **zero driver changes**, and every multi-touch-capable platform gets it for free.

## 2. Architecture — three layers

```
YAML command (pinch / dragAndDrop / pullToRefresh / swipeRowAction / edgeSwipe)
   │  Orchestra interprets
Layer 2  Composite command → Maestro core method (compute geometry → call primitive → waitForAppToSettle)
   │
Layer 1  Host geometry library: pure fn  bounds → List<PointerPath>  (write once, cross-platform)
   │
Layer 0  Driver.performGesture(pointers)   ← the only new primitive
```

## 3. Layer 0 — the primitive

In `maestro-client`:

```kotlin
data class Keyframe(val timeMs: Long, val point: Point)
data class PointerPath(val pointerId: Int, val keyframes: List<Keyframe>)

interface Driver {
    // Default throws a clear error so drivers that can't do multi-touch degrade gracefully
    // (same pattern as the Harmony/devicectl unsupported methods).
    fun performGesture(pointers: List<PointerPath>): Unit =
        throw UnsupportedOperationException("performGesture (multi-touch) not supported by ${name()}")
}

enum class Capability {
    FAST_HIERARCHY,
    MULTITOUCH,   // NEW — declared by drivers that implement performGesture
}
```

### Android realization

- **proto** (`maestro-proto/.../maestro_android.proto`): add
  ```proto
  rpc performGesture(GestureRequest) returns (GestureResponse) {}
  message GestureRequest { repeated Pointer pointers = 1; }
  message Pointer { int32 pointerId = 1; repeated Keyframe keyframes = 2; }
  message Keyframe { int64 timeMs = 1; int32 x = 2; int32 y = 3; }
  message GestureResponse {}
  ```
- **on-device** (`maestro-android` `MaestroDriverService`): handler maps `GestureRequest` → `PointerCoords[][]` and calls **`UiDevice.performMultiPointerGesture(PointerCoords[]...)`** (UiAutomator's native multi-touch). Each `Pointer` → one `PointerCoords[]` (sampled from its keyframes).
- **host** (`maestro-client` `AndroidDriver`): `performGesture` builds `GestureRequest`, sends via the existing gRPC `blockingStubWithTimeout`; `capabilities()` adds `MULTITOUCH`.

> v1 uses `performMultiPointerGesture` (native, sufficient). Per-keyframe precise timing/velocity via raw `MotionEvent` injection (`UiAutomation.injectInputEvent`) is a **later fidelity fast-path**, not in this slice. This matches the chosen "generic-trajectory-first" strategy.

Note: `tap` already goes through the gRPC server, but `swipe`/`longPress`/`pressKey` currently go through `dadb.shell("input ...")`. `adb input` cannot do multi-touch, which is exactly why the primitive must live on the on-device UiAutomator path.

## 4. Layer 1 — host geometry library

New `GestureGeometry` (host, `maestro-client`) — pure functions, no device dependency, fully unit-testable:

- `pinch(bounds, direction, scale): List<PointerPath>`
- `drag(from: Point, to: Point, dwellMs: Long): List<PointerPath>`
- `pull(bounds, distanceRatio): List<PointerPath>`
- `rowSwipe(rowBounds, direction, distance): List<PointerPath>`
- `edge(screen, from): List<PointerPath>`

## 5. Layer 2 — first batch (5 composites)

YAGNI: exactly these five in v1.

| YAML command | pointers | geometry | notes |
|---|---|---|---|
| `pinch: {on?, direction: in/out, scale?}` | **2** | center `c`; two pointers along a diagonal start at `c ± startOffset`, end at `c ± endOffset` where ratio = `scale` (out = zoom-in / spread; in = pinch-together) | only multi-pointer composite; maps/images |
| `dragAndDrop: {from, to, dwellMs?}` | 1 | down@from-center → dwell (trigger drag) → move → to-center → up | reorder / drag-to-trash |
| `pullToRefresh: {on?}` | 1 | down near top of the scrollable (or screen top band) → move down ~60% height → up; slow enough to trigger overscroll | very high frequency |
| `swipeRowAction: {row, action: left/right, distance?}` | 1 | down@row-center → horizontal move by `distance` → up (reveals trailing/leading actions) | iOS/Android list rows; v1 only reveals (tapping the revealed button stays a separate `tapOn`) |
| `edgeSwipe: {from: left/right/top/bottom}` | 1 | down ON the screen edge → move inward → up; `from=left` == iOS-style back | edge navigation |

Every composite, uniformly: **compute PointerPath(s) → `driver.performGesture(...)` → `waitForAppToSettle`** (bakes anti-flakiness in). Four of five are single-pointer, one (pinch) is multi-pointer, but **all route through the same primitive** for uniform dwell/timing control (more expressive than the old `swipe`).

## 6. Cross-cutting concerns

- **Capability + graceful degradation**: a composite requiring `MULTITOUCH` (pinch) is only allowed when `capabilities()` contains `MULTITOUCH`; otherwise `performGesture` throws a clear `UnsupportedOperationException`, surfaced by Orchestra as a readable error. Single-pointer composites also run via `performGesture`, so they too require a driver that implements it (Android does in this slice).
- **Determinism**: standardized durations; auto `waitForAppToSettle` after each composite.
- **Observability for tests**: `FakeDriver.performGesture` records the received `List<PointerPath>` — this is the unit-test observation point.

## 7. Testing

- **Primary — FakeDriver unit tests (`maestro-test`), no device**: assert each composite produces the correct pointer paths, e.g.:
  - `pinch out on element X` → 2 pointers spreading from center with the expected start/end coords and ratio.
  - `dragAndDrop A→B` → 1 pointer, first keyframe down@A-center, last keyframe up@B-center, with a dwell gap.
  - `pullToRefresh` → 1 pointer moving downward ~60% of the scrollable height.
  - `swipeRowAction left` → 1 pointer moving horizontally left by `distance` from row center.
  - `edgeSwipe from=left` → 1 pointer starting at x≈0 moving inward.
  This validates all Layer 1/2 geometry without a device — the repo's existing FakeDriver pattern.
- **Secondary — real-device smoke**: on the connected Android device, run a small flow doing `pinch` + `dragAndDrop` against a real app and confirm visually.

## 8. Blast radius (files)

- `maestro-proto` — +1 RPC and messages (`GestureRequest`/`Pointer`/`Keyframe`/`GestureResponse`).
- `maestro-android` — on-device `performGesture` handler; **requires rebuilding `maestro-server.apk`** (gradle finalizer output).
- `maestro-client` — `PointerPath`/`Keyframe`, `Driver.performGesture` default + `Capability.MULTITOUCH`, `AndroidDriver.performGesture` + `capabilities()`, `GestureGeometry`.
- `maestro-orchestra-models` — 5 command models + YAML schema.
- `maestro-orchestra` — `Orchestra` dispatch for the 5 commands → Maestro core composite methods.
- `maestro-test` — `FakeDriver.performGesture` recording + unit tests.

## 9. Risks & out of scope

- **Risk — APK rebuild**: the on-device change requires rebuilding `maestro-server.apk`, which needs a working Android build toolchain (SDK). If unavailable, the on-device leg may be blocked; **the FakeDriver-tested host core (Layers 0/1/2 geometry + composites + unit tests) is independently deliverable and unaffected** — stage it the same way the devicectl work was layered.
- **Out of scope (YAGNI)**: iOS / Harmony / Web drivers; raw-MotionEvent precise-timing fast-path; rotate / slider / scrub / multi-finger-swipe / hardware-key additions (`KeyCode` already covers volume/power/home/lock/back); auto-tapping the revealed button inside `swipeRowAction`.

## 10. Acceptance criteria (v1 done =)

1. `Driver.performGesture` + `PointerPath`/`Keyframe` + `Capability.MULTITOUCH` exist; non-implementing drivers throw a clear error.
2. `GestureGeometry` + the 5 composite Maestro-core methods exist and are reachable from YAML via Orchestra.
3. `AndroidDriver.performGesture` implemented over a new gRPC RPC backed by `performMultiPointerGesture`; `AndroidDriver.capabilities()` reports `MULTITOUCH`.
4. FakeDriver unit tests for all 5 composites pass (geometry asserted without a device).
5. `maestro-client` + `maestro-test` compile; FakeDriver suite green.
6. (Best-effort) on-device Android smoke for `pinch` + `dragAndDrop` confirmed, contingent on the Android build toolchain.

## 11. Implementation outcome (2026-06-22) — all three on-device platforms

Phase B was completed for **Android, iOS, and Harmony** (the design's "out of scope"
iOS/Harmony were brought in scope) and verified on real devices/simulator. Key
findings that the design did not anticipate:

- **Android — `performMultiPointerGesture` requires ≥2 pointers.** The 4 single-finger
  composites (pullToRefresh/dragAndDrop/swipeRowAction/edgeSwipe) failed with
  `INTERNAL: Must provide coordinates for at least 2 pointers`. Fix: single-pointer
  gestures go through `UiDevice.swipe(Point[], segmentSteps)` (a single-finger timed
  path); only the 2-finger pinch uses `performMultiPointerGesture`. Both are reached
  via `UiDeviceExt` because `InteractionController.performMultiPointerGesture` and
  `UiDevice.getInteractionController()` are package-private in uiautomator 2.3.0.
- **Android — the generated gRPC service descriptor lives in `maestro-app.apk`, not
  `maestro-server.apk`.** `assembleAndroidTest` only rebuilds the test apk
  (`copyMaestroServer`); the app apk (`dev.mobile.maestro`, which contains
  `MaestroDriverGrpc.bindService`) is rebuilt by a separate `assemble`/`copyMaestroAndroid`.
  Without rebuilding it, `performGesture` is `UNIMPLEMENTED` on-device. **Both apks must
  be rebuilt** when the proto changes.
- **iOS — true multi-finger is fully supported** via the already-vendored private
  XCTest APIs: one `XCPointerEventPath` per pointer (`moveToPoint:atOffset:` per
  keyframe) added to one `XCSynthesizedEventRecord` (`multiFinger` style for ≥2
  pointers), dispatched via `EventTarget`. New `performGesture` HTTP route on the
  runner; `IOSDriver.capabilities()` reports `MULTITOUCH`. All 5 composites work,
  including real 2-finger pinch (verified zooming Apple Maps). The runner is a
  prebuilt artifact, so new Swift files must be registered in the `.xcodeproj` and the
  runner zips rebuilt (`buildIosDriver`).
- **Harmony — single-pointer only.** The reachable input layer (`uitest uiInput swipe`)
  is single-finger and velocity-based, with no verified multi-pointer primitive (the
  daemon `agent.so` is an external prebuilt). `HarmonyDriver.performGesture` collapses a
  single pointer's keyframes to `uiInputSwipe`; multi-pointer (pinch) throws a clear
  `UnsupportedOperationException` and `MULTITOUCH` is intentionally NOT advertised. The
  4 single-finger composites work; pinch degrades loudly.

**Verification (real devices):** Android (Huawei CLT-AL01) — pullToRefresh injects the
computed path (UiDevice "Swiping between [points]"), pinch registered by the system
multi-pointer detector (HiTouch). Harmony (real device) — single-finger flow fully
green, pinch throws the expected error. iOS (simulator, same runner code as device) —
full flow green incl. 2-finger pinch visibly zooming Maps. Host unit suites
(`maestro-client`/`maestro-test`/`maestro-orchestra`) green.

> Device note: on Huawei EMUI the instrumentation can be suspended by the vendor power
> manager (`HibStrategy`) mid-flow, and the vendor "纯净模式" prompts on every apk
> (re)install — both are environmental, unrelated to the gesture implementation. Use
> `--reinstall-driver=false` after a one-time manual install to avoid the prompts.
