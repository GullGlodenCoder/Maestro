# Multi-touch Gesture Primitive + 5 Composites Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a single multi-touch `Driver.performGesture` primitive plus 5 host-level gesture composites (pinch, dragAndDrop, pullToRefresh, swipeRowAction, edgeSwipe), with an Android driver implementation.

**Architecture:** One irreducible primitive (`performGesture(List<PointerPath>)`) sinks into `Driver`; all named gestures are pure geometry computed in the host layer from element/screen `Bounds`. Composites call geometry → `performGesture` → `waitForAppToSettle`. Android realizes the primitive over a new gRPC RPC backed by UiAutomator's `performMultiPointerGesture`.

**Tech Stack:** Kotlin, JUnit5 + Google Truth + MockK, gRPC/protobuf (`maestro-proto`), UiAutomator (`maestro-android`), coroutines.

**Phasing:** Phase A (Tasks 1–5) is the host core — fully verifiable with `FakeDriver`, no device, no Android toolchain. Phase B (Tasks 6–9) is the Android on-device leg and requires rebuilding `maestro-server.apk` (Android SDK). Phase A is independently deliverable.

> **Status (2026-06-22): DONE — and extended to all three on-device platforms.** Phase B
> shipped for Android, iOS, and Harmony, each verified on real hardware (iOS via
> simulator, same runner code). Real-device testing corrected two Android assumptions in
> this plan — see the design doc §11 "Implementation outcome":
> (1) `performMultiPointerGesture` needs ≥2 pointers, so single-finger composites use
> `UiDevice.swipe(Point[], steps)` and only pinch uses `performMultiPointerGesture`;
> (2) the generated `MaestroDriverGrpc` lives in `maestro-app.apk`, so **both** apks must
> be rebuilt (`copyMaestroAndroid` + `copyMaestroServer`), not just the server apk in Task 7.
> iOS uses true multi-finger `XCSynthesizedEventRecord`; Harmony is single-pointer only
> (pinch throws `UnsupportedOperationException`).

**Reference patterns in the codebase (read these while implementing):**
- Driver interface: `maestro-client/src/main/java/maestro/Driver.kt`
- Capability enum: `maestro-client/src/main/java/maestro/Capability.kt`
- `Point` / `Bounds`: `maestro-client/src/main/java/maestro/Point.kt`, `maestro/UiElement.kt`
- FakeDriver pattern: `maestro-test/src/main/kotlin/maestro/test/drivers/FakeDriver.kt`
- Command model template (`SwipeCommand`): `maestro-orchestra-models/src/main/java/maestro/orchestra/Commands.kt:67`
- Orchestra dispatch template (`swipeCommand`): `maestro-orchestra/src/main/java/maestro/orchestra/Orchestra.kt:1536`
- Maestro core template (`swipe`): `maestro-client/src/main/java/maestro/Maestro.kt:123`
- Android gRPC call template (`tap`): `maestro-client/src/main/java/maestro/drivers/AndroidDriver.kt:265`
- Android proto: `maestro-proto/src/main/proto/maestro_android.proto`
- Android on-device service: `maestro-android/src/androidTest/java/dev/mobile/maestro/MaestroDriverService.kt`

---

## PHASE A — Host core (device-free, FakeDriver-verified)

### Task 1: Layer 0 — primitive types, capability, driver default

**Files:**
- Create: `maestro-client/src/main/java/maestro/PointerPath.kt`
- Modify: `maestro-client/src/main/java/maestro/Capability.kt`
- Modify: `maestro-client/src/main/java/maestro/Driver.kt` (add method near the existing `queryOnDeviceElements` default, ~line 109)
- Modify: `maestro-test/src/main/kotlin/maestro/test/drivers/FakeDriver.kt`
- Test: `maestro-test/src/test/kotlin/maestro/PerformGestureCapabilityTest.kt`

- [ ] **Step 1: Write the failing test**

```kotlin
// maestro-test/src/test/kotlin/maestro/PerformGestureCapabilityTest.kt
package maestro

import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import maestro.test.drivers.FakeDriver
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class PerformGestureCapabilityTest {

    @Test
    fun `fake driver declares MULTITOUCH and records performGesture`() {
        val driver = FakeDriver()
        driver.open()
        assertThat(driver.capabilities()).contains(Capability.MULTITOUCH)

        val paths = listOf(
            PointerPath(0, listOf(Keyframe(0, Point(10, 10)), Keyframe(100, Point(20, 20))))
        )
        driver.performGesture(paths)
        driver.assertAnyEvent { it is FakeDriver.Event.PerformGesture && it.pointers == paths }
    }

    @Test
    fun `driver default performGesture throws Unsupported`() {
        // A mockk that calls the real interface default (no override) must throw.
        val driver = mockk<Driver>()
        every { driver.name() } returns "spy"
        every { driver.performGesture(any()) } answers { callOriginal() }
        assertThrows<UnsupportedOperationException> { driver.performGesture(emptyList()) }
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :maestro-test:test --tests "maestro.PerformGestureCapabilityTest"`
Expected: FAIL — `PointerPath`/`Keyframe`/`Capability.MULTITOUCH`/`FakeDriver.Event.PerformGesture` unresolved.

- [ ] **Step 3: Create primitive types**

```kotlin
// maestro-client/src/main/java/maestro/PointerPath.kt
package maestro

/** One keyframe of a pointer path: absolute screen point at a relative time (ms from gesture start). */
data class Keyframe(val timeMs: Long, val point: Point)

/** A single finger's timed path. pointerId is 0-based and unique within one performGesture call. */
data class PointerPath(val pointerId: Int, val keyframes: List<Keyframe>)
```

- [ ] **Step 4: Add MULTITOUCH capability**

```kotlin
// maestro-client/src/main/java/maestro/Capability.kt
enum class Capability {
    FAST_HIERARCHY,
    MULTITOUCH,
}
```

- [ ] **Step 5: Add Driver default**

```kotlin
// maestro-client/src/main/java/maestro/Driver.kt  (add alongside queryOnDeviceElements default)
fun performGesture(pointers: List<PointerPath>) {
    throw UnsupportedOperationException("performGesture (multi-touch) not supported by ${name()}")
}
```

- [ ] **Step 6: Make FakeDriver record + declare capability**

In `FakeDriver.kt`: add a `performGesture` override (near `swipe`), a new `Event.PerformGesture` (in the sealed `Event` class), and a `capabilities()` override.

```kotlin
// near the other input overrides
override fun performGesture(pointers: List<PointerPath>) {
    ensureOpen()
    events += Event.PerformGesture(pointers)
}

override fun capabilities(): List<Capability> = listOf(Capability.MULTITOUCH)

// inside sealed class Event { ... }
data class PerformGesture(val pointers: List<PointerPath>) : Event(), UserInteraction
```

Add `import maestro.PointerPath` if not already covered by the `maestro.*`-style imports (FakeDriver imports types individually — add `import maestro.PointerPath`).

- [ ] **Step 7: Run tests to verify pass**

Run: `./gradlew :maestro-test:test --tests "maestro.PerformGestureCapabilityTest"`
Expected: PASS (2 tests).

- [ ] **Step 8: Commit**

```bash
git add maestro-client/src/main/java/maestro/PointerPath.kt \
        maestro-client/src/main/java/maestro/Capability.kt \
        maestro-client/src/main/java/maestro/Driver.kt \
        maestro-test/src/main/kotlin/maestro/test/drivers/FakeDriver.kt \
        maestro-test/src/test/kotlin/maestro/PerformGestureCapabilityTest.kt
git commit -m "feat(gestures): add performGesture primitive, MULTITOUCH capability, FakeDriver recording"
```

---

### Task 2: Layer 1 — GestureGeometry pure functions

**Files:**
- Create: `maestro-client/src/main/java/maestro/GestureGeometry.kt`
- Test: `maestro-client/src/test/kotlin/maestro/GestureGeometryTest.kt`

- [ ] **Step 1: Write the failing test**

```kotlin
// maestro-client/src/test/kotlin/maestro/GestureGeometryTest.kt
package maestro

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class GestureGeometryTest {

    private val box = Bounds(x = 100, y = 100, width = 200, height = 400) // center (200, 300)

    @Test
    fun `pinch out produces 2 pointers spreading from center`() {
        val paths = GestureGeometry.pinch(box, out = true, scale = 1.0, durationMs = 300)
        assertThat(paths).hasSize(2)
        // both start at center, end at opposite corners
        assertThat(paths[0].keyframes.first().point).isEqualTo(Point(200, 300))
        assertThat(paths[1].keyframes.first().point).isEqualTo(Point(200, 300))
        assertThat(paths[0].keyframes.last().point).isEqualTo(Point(100, 100)) // c - half
        assertThat(paths[1].keyframes.last().point).isEqualTo(Point(300, 500)) // c + half
    }

    @Test
    fun `drag has down, dwell, move, single pointer`() {
        val paths = GestureGeometry.drag(Point(10, 10), Point(90, 90), dwellMs = 200, durationMs = 300)
        assertThat(paths).hasSize(1)
        val kf = paths[0].keyframes
        assertThat(kf.first().point).isEqualTo(Point(10, 10))
        assertThat(kf.last().point).isEqualTo(Point(90, 90))
        assertThat(kf.last().timeMs).isEqualTo(500) // dwell + duration
        assertThat(kf.any { it.timeMs == 200L && it.point == Point(10, 10) }).isTrue() // dwell hold
    }

    @Test
    fun `pull moves downward by ratio of height`() {
        val paths = GestureGeometry.pull(box, distanceRatio = 0.6, durationMs = 400)
        val kf = paths.single().keyframes
        assertThat(kf.first().point.x).isEqualTo(200)         // centered x
        assertThat(kf.last().point.y - kf.first().point.y).isEqualTo(240) // 0.6 * 400
    }

    @Test
    fun `rowSwipe left moves horizontally from row center`() {
        val row = Bounds(0, 50, 300, 80) // center (150, 90)
        val kf = GestureGeometry.rowSwipe(row, leftward = true, distance = 120, durationMs = 200).single().keyframes
        assertThat(kf.first().point).isEqualTo(Point(150, 90))
        assertThat(kf.last().point).isEqualTo(Point(30, 90))
    }

    @Test
    fun `edge from LEFT starts at x=0 and moves inward`() {
        val screen = Bounds(0, 0, 1080, 1920)
        val kf = GestureGeometry.edge(screen, Edge.LEFT, inset = 200, durationMs = 200).single().keyframes
        assertThat(kf.first().point.x).isEqualTo(0)
        assertThat(kf.last().point.x).isEqualTo(200)
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :maestro-client:test --tests "maestro.GestureGeometryTest"`
Expected: FAIL — `GestureGeometry`/`Edge` unresolved.

- [ ] **Step 3: Implement GestureGeometry**

```kotlin
// maestro-client/src/main/java/maestro/GestureGeometry.kt
package maestro

enum class Edge { LEFT, RIGHT, TOP, BOTTOM }

object GestureGeometry {

    fun pinch(bounds: Bounds, out: Boolean, scale: Double, durationMs: Long): List<PointerPath> {
        val cx = bounds.x + bounds.width / 2
        val cy = bounds.y + bounds.height / 2
        val hx = (bounds.width / 2.0 * scale).toInt()
        val hy = (bounds.height / 2.0 * scale).toInt()
        val center = Point(cx, cy)
        val cornerA = Point(cx - hx, cy - hy)
        val cornerB = Point(cx + hx, cy + hy)
        return if (out) {
            listOf(line(0, center, cornerA, durationMs), line(1, center, cornerB, durationMs))
        } else {
            listOf(line(0, cornerA, center, durationMs), line(1, cornerB, center, durationMs))
        }
    }

    fun drag(from: Point, to: Point, dwellMs: Long, durationMs: Long): List<PointerPath> {
        val kf = mutableListOf(Keyframe(0, from))
        if (dwellMs > 0) kf += Keyframe(dwellMs, from)
        kf += Keyframe(dwellMs + durationMs, to)
        return listOf(PointerPath(0, kf))
    }

    fun pull(bounds: Bounds, distanceRatio: Double, durationMs: Long): List<PointerPath> {
        val x = bounds.x + bounds.width / 2
        val yStart = bounds.y + (bounds.height * 0.15).toInt()
        val yEnd = yStart + (bounds.height * distanceRatio).toInt()
        return listOf(line(0, Point(x, yStart), Point(x, yEnd), durationMs))
    }

    fun rowSwipe(row: Bounds, leftward: Boolean, distance: Int, durationMs: Long): List<PointerPath> {
        val y = row.y + row.height / 2
        val xStart = row.x + row.width / 2
        val xEnd = if (leftward) xStart - distance else xStart + distance
        return listOf(line(0, Point(xStart, y), Point(xEnd, y), durationMs))
    }

    fun edge(screen: Bounds, from: Edge, inset: Int, durationMs: Long): List<PointerPath> {
        val midY = screen.y + screen.height / 2
        val midX = screen.x + screen.width / 2
        val (a, b) = when (from) {
            Edge.LEFT -> Point(screen.x, midY) to Point(screen.x + inset, midY)
            Edge.RIGHT -> Point(screen.x + screen.width, midY) to Point(screen.x + screen.width - inset, midY)
            Edge.TOP -> Point(midX, screen.y) to Point(midX, screen.y + inset)
            Edge.BOTTOM -> Point(midX, screen.y + screen.height) to Point(midX, screen.y + screen.height - inset)
        }
        return listOf(line(0, a, b, durationMs))
    }

    private fun line(id: Int, a: Point, b: Point, durationMs: Long) =
        PointerPath(id, listOf(Keyframe(0, a), Keyframe(durationMs, b)))
}
```

- [ ] **Step 4: Run tests to verify pass**

Run: `./gradlew :maestro-client:test --tests "maestro.GestureGeometryTest"`
Expected: PASS (5 tests).

- [ ] **Step 5: Commit**

```bash
git add maestro-client/src/main/java/maestro/GestureGeometry.kt \
        maestro-client/src/test/kotlin/maestro/GestureGeometryTest.kt
git commit -m "feat(gestures): add GestureGeometry pure-function library + tests"
```

---

### Task 3: Layer 2 — Maestro core composite methods

**Files:**
- Modify: `maestro-client/src/main/java/maestro/Maestro.kt` (add near `swipe`, ~line 159)
- Test: `maestro-client/src/test/kotlin/maestro/MaestroGestureCompositeTest.kt`

The five methods follow the `Maestro.swipe` shape (`maestro-client/src/main/java/maestro/Maestro.kt:123`): compute geometry, run `driver.performGesture(...)` inside `runInterruptible(Dispatchers.IO)`, then `waitForAppToSettle(...)`.

- [ ] **Step 1: Write the failing test**

```kotlin
// maestro-client/src/test/kotlin/maestro/MaestroGestureCompositeTest.kt
package maestro

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import maestro.test.drivers.FakeDriver
import org.junit.jupiter.api.Test

class MaestroGestureCompositeTest {

    private fun maestro(): Pair<Maestro, FakeDriver> {
        val driver = FakeDriver()
        driver.open()
        return Maestro(driver) to driver
    }

    @Test
    fun `pinchOnScreen out emits a 2-pointer PerformGesture`() = runBlocking {
        val (m, driver) = maestro()
        m.pinch(bounds = null, out = true, scale = 1.0, durationMs = 300)
        driver.assertAnyEvent {
            it is FakeDriver.Event.PerformGesture && it.pointers.size == 2
        }
    }

    @Test
    fun `dragAndDrop emits a single-pointer PerformGesture from start to end`() = runBlocking {
        val (m, driver) = maestro()
        m.dragAndDrop(Point(10, 10), Point(90, 90), dwellMs = 200, durationMs = 300)
        driver.assertAnyEvent {
            it is FakeDriver.Event.PerformGesture &&
                it.pointers.size == 1 &&
                it.pointers[0].keyframes.first().point == Point(10, 10) &&
                it.pointers[0].keyframes.last().point == Point(90, 90)
        }
    }
}
```

(Add analogous assertions for `pullToRefresh`, `swipeRowAction`, `edgeSwipe` once their signatures exist — see Step 3.)

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :maestro-client:test --tests "maestro.MaestroGestureCompositeTest"`
Expected: FAIL — `Maestro.pinch`/`dragAndDrop` unresolved.

- [ ] **Step 3: Implement the 5 core methods**

Add to `Maestro.kt`. `bounds = null` means "whole screen" — derive screen `Bounds` from `deviceInfo()` (use `widthGrid`/`heightGrid`, matching how `swipe` derives coordinates).

```kotlin
private fun screenBounds(): Bounds {
    val info = deviceInfo()
    return Bounds(0, 0, info.widthGrid, info.heightGrid)
}

suspend fun pinch(bounds: Bounds?, out: Boolean, scale: Double, durationMs: Long = 400, waitToSettleTimeoutMs: Int? = null) {
    val target = bounds ?: screenBounds()
    val paths = GestureGeometry.pinch(target, out, scale, durationMs)
    runInterruptible(Dispatchers.IO) { driver.performGesture(paths) }
    waitForAppToSettle(waitToSettleTimeoutMs = waitToSettleTimeoutMs)
}

suspend fun dragAndDrop(from: Point, to: Point, dwellMs: Long = 200, durationMs: Long = 400, waitToSettleTimeoutMs: Int? = null) {
    val paths = GestureGeometry.drag(from, to, dwellMs, durationMs)
    runInterruptible(Dispatchers.IO) { driver.performGesture(paths) }
    waitForAppToSettle(waitToSettleTimeoutMs = waitToSettleTimeoutMs)
}

suspend fun pullToRefresh(bounds: Bounds?, durationMs: Long = 500, waitToSettleTimeoutMs: Int? = null) {
    val target = bounds ?: screenBounds()
    val paths = GestureGeometry.pull(target, distanceRatio = 0.6, durationMs = durationMs)
    runInterruptible(Dispatchers.IO) { driver.performGesture(paths) }
    waitForAppToSettle(waitToSettleTimeoutMs = waitToSettleTimeoutMs)
}

suspend fun swipeRowAction(rowBounds: Bounds, leftward: Boolean, distance: Int, durationMs: Long = 300, waitToSettleTimeoutMs: Int? = null) {
    val paths = GestureGeometry.rowSwipe(rowBounds, leftward, distance, durationMs)
    runInterruptible(Dispatchers.IO) { driver.performGesture(paths) }
    waitForAppToSettle(waitToSettleTimeoutMs = waitToSettleTimeoutMs)
}

suspend fun edgeSwipe(from: Edge, durationMs: Long = 300, waitToSettleTimeoutMs: Int? = null) {
    val screen = screenBounds()
    val inset = screen.width / 3
    val paths = GestureGeometry.edge(screen, from, inset, durationMs)
    runInterruptible(Dispatchers.IO) { driver.performGesture(paths) }
    waitForAppToSettle(waitToSettleTimeoutMs = waitToSettleTimeoutMs)
}
```

Ensure imports `kotlinx.coroutines.Dispatchers`, `kotlinx.coroutines.runInterruptible` already present (they are — used by existing `swipe`).

- [ ] **Step 4: Run tests to verify pass**

Run: `./gradlew :maestro-client:test --tests "maestro.MaestroGestureCompositeTest"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add maestro-client/src/main/java/maestro/Maestro.kt \
        maestro-client/src/test/kotlin/maestro/MaestroGestureCompositeTest.kt
git commit -m "feat(gestures): add 5 composite gesture methods to Maestro core"
```

---

### Task 4: Layer 2 — Orchestra command models

**Files:**
- Modify: `maestro-orchestra-models/src/main/java/maestro/orchestra/Commands.kt` (add 5 commands after `SwipeCommand`, ~line 78)

Each command mirrors `SwipeCommand`'s shape: a `data class ... : Command` with `override val label: String?` and `override val optional: Boolean`, plus a `description()`/`evaluateScripts()` if the `Command` interface requires them (check the interface body at `Commands.kt:45` and copy the same overrides `SwipeCommand` provides).

- [ ] **Step 1: Add command models**

```kotlin
// maestro-orchestra-models/.../Commands.kt — after SwipeCommand
data class PinchCommand(
    val elementSelector: ElementSelector? = null,
    val out: Boolean = true,
    val scale: Double = 1.0,
    val duration: Long = 400,
    override val label: String? = null,
    override val optional: Boolean = false,
) : Command { /* mirror SwipeCommand's description()/evaluateScripts() overrides */ }

data class DragAndDropCommand(
    val from: ElementSelector,
    val to: ElementSelector,
    val dwellMs: Long = 200,
    val duration: Long = 400,
    override val label: String? = null,
    override val optional: Boolean = false,
) : Command { /* ... */ }

data class PullToRefreshCommand(
    val elementSelector: ElementSelector? = null,
    override val label: String? = null,
    override val optional: Boolean = false,
) : Command { /* ... */ }

data class SwipeRowActionCommand(
    val row: ElementSelector,
    val leftward: Boolean = true,
    val distance: Int = 200,
    override val label: String? = null,
    override val optional: Boolean = false,
) : Command { /* ... */ }

data class EdgeSwipeCommand(
    val from: maestro.Edge = maestro.Edge.LEFT,
    override val label: String? = null,
    override val optional: Boolean = false,
) : Command { /* ... */ }
```

When implementing, open `SwipeCommand` (same file) and copy verbatim the bodies of every interface method it overrides (e.g. `description()`, `evaluateScripts()`), adapting the text — do NOT leave the `/* ... */` comments. The `Command` interface members are at `Commands.kt:45`.

- [ ] **Step 2: Compile to verify**

Run: `./gradlew :maestro-orchestra-models:compileKotlin`
Expected: BUILD SUCCESSFUL (no test yet — exercised in Task 5).

- [ ] **Step 3: Commit**

```bash
git add maestro-orchestra-models/src/main/java/maestro/orchestra/Commands.kt
git commit -m "feat(gestures): add 5 gesture command models"
```

---

### Task 5: Layer 2 — Orchestra dispatch + YAML + integration test

**Files:**
- Modify: `maestro-orchestra/src/main/java/maestro/orchestra/Orchestra.kt` (add `is PinchCommand -> ...` etc. in the `when (command)` block ~line 348, and the 5 private executor functions following `swipeCommand` at line 1536)
- Modify: `maestro-orchestra/src/main/java/maestro/orchestra/yaml/YamlFluentCommand.kt` (add YAML keys mirroring the existing `swipe` entry)
- Test: `maestro-test/src/test/kotlin/maestro/test/GestureIntegrationTest.kt`

- [ ] **Step 1: Write the failing integration test**

```kotlin
// maestro-test/src/test/kotlin/maestro/test/GestureIntegrationTest.kt
package maestro.test

import maestro.Maestro
import maestro.Point
import maestro.orchestra.DragAndDropCommand
import maestro.orchestra.MaestroCommand
import maestro.orchestra.Orchestra
import maestro.orchestra.ElementSelector
import maestro.test.drivers.FakeDriver
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

class GestureIntegrationTest {
    @Test
    fun `dragAndDrop command drives performGesture via Orchestra`() = runBlocking {
        val driver = FakeDriver()
        driver.open()
        // Lay out two findable elements "src" and "dst" on the fake layout — follow the
        // FakeLayoutElement pattern used by other tests in maestro-test (IntegrationTest.kt).
        val maestro = Maestro(driver)
        val orchestra = Orchestra(maestro)
        orchestra.runFlow(listOf(MaestroCommand(
            dragAndDropCommand = DragAndDropCommand(
                from = ElementSelector(textRegex = "src"),
                to = ElementSelector(textRegex = "dst"),
            )
        )))
        driver.assertAnyEvent { it is FakeDriver.Event.PerformGesture && it.pointers.size == 1 }
    }
}
```

Note: copy the exact element-layout setup and `MaestroCommand` construction style from `maestro-test/src/test/.../IntegrationTest.kt` (it shows how to register `FakeLayoutElement`s and run commands). `MaestroCommand` needs a new `dragAndDropCommand` field — see Step 3.

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :maestro-test:test --tests "maestro.test.GestureIntegrationTest"`
Expected: FAIL — `MaestroCommand.dragAndDropCommand` and Orchestra dispatch missing.

- [ ] **Step 3: Wire MaestroCommand + Orchestra dispatch**

In `maestro-orchestra-models/.../MaestroCommand.kt`: add the 5 new commands as nullable fields exactly like the existing `swipeCommand` field (constructor param + included in `asCommand()`/`description()` aggregation — copy the swipe field's treatment).

In `Orchestra.kt` `executeCommand` `when (command)` block (line ~348): add
```kotlin
is PinchCommand -> pinchCommand(command)
is DragAndDropCommand -> dragAndDropCommand(command)
is PullToRefreshCommand -> pullToRefreshCommand(command)
is SwipeRowActionCommand -> swipeRowActionCommand(command)
is EdgeSwipeCommand -> edgeSwipeCommand(command)
```

Add the executors near `swipeCommand` (line 1536), following its `findElement(selector, optional = command.optional)` → `maestro.X(...)` → `return true` shape. Example:
```kotlin
private suspend fun dragAndDropCommand(command: DragAndDropCommand): Boolean {
    val fromEl = findElement(command.from, optional = command.optional).element.bounds.center()
    val toEl = findElement(command.to, optional = command.optional).element.bounds.center()
    maestro.dragAndDrop(fromEl, toEl, command.dwellMs, command.duration)
    return true
}

private suspend fun pinchCommand(command: PinchCommand): Boolean {
    val bounds = command.elementSelector?.let { findElement(it, optional = command.optional).element.bounds }
    maestro.pinch(bounds, command.out, command.scale, command.duration)
    return true
}

private suspend fun pullToRefreshCommand(command: PullToRefreshCommand): Boolean {
    val bounds = command.elementSelector?.let { findElement(it, optional = command.optional).element.bounds }
    maestro.pullToRefresh(bounds)
    return true
}

private suspend fun swipeRowActionCommand(command: SwipeRowActionCommand): Boolean {
    val rowBounds = findElement(command.row, optional = command.optional).element.bounds
    maestro.swipeRowAction(rowBounds, command.leftward, command.distance)
    return true
}

private suspend fun edgeSwipeCommand(command: EdgeSwipeCommand): Boolean {
    maestro.edgeSwipe(command.from)
    return true
}
```
`Bounds.center()` — if no such helper exists, add `fun Bounds.center() = Point(x + width / 2, y + height / 2)` in `UiElement.kt` (where `toUiElementOrNull` already parses bounds).

- [ ] **Step 4: Wire YAML**

In `YamlFluentCommand.kt`, add `pinch`, `dragAndDrop`, `pullToRefresh`, `swipeRowAction`, `edgeSwipe` fields mirroring the existing `swipe` field, each mapping to a `MaestroCommand(...Command = ...)`. Follow the exact serialization annotations the file uses for `swipe`.

- [ ] **Step 5: Run tests to verify pass**

Run: `./gradlew :maestro-test:test --tests "maestro.test.GestureIntegrationTest"`
Expected: PASS.

- [ ] **Step 6: Run the full host module tests (no regressions)**

Run: `./gradlew :maestro-client:test :maestro-orchestra:test :maestro-test:test`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 7: Commit**

```bash
git add maestro-orchestra maestro-orchestra-models maestro-client maestro-test
git commit -m "feat(gestures): wire 5 gesture commands through Orchestra + YAML, add integration test"
```

**Phase A is now complete and fully verified without a device.**

---

## PHASE B — Android on-device (requires Android SDK; rebuilds maestro-server.apk)

> Gate: confirm the Android toolchain works first — `./gradlew :maestro-android:assembleAndroidTest` must succeed. If it does not, STOP and report; Phase A still stands on its own.

### Task 6: proto — performGesture RPC

**Files:**
- Modify: `maestro-proto/src/main/proto/maestro_android.proto`

- [ ] **Step 1: Add RPC + messages**

```proto
// inside service MaestroDriver { ... }
rpc performGesture(GestureRequest) returns (GestureResponse) {}

message GestureRequest { repeated GesturePointer pointers = 1; }
message GesturePointer { int32 pointerId = 1; repeated GestureKeyframe keyframes = 2; }
message GestureKeyframe { int64 timeMs = 1; int32 x = 2; int32 y = 3; }
message GestureResponse {}
```

- [ ] **Step 2: Regenerate + compile proto**

Run: `./gradlew :maestro-proto:build`
Expected: BUILD SUCCESSFUL; generated `MaestroDriverGrpc` now has `performGesture`.

- [ ] **Step 3: Commit**

```bash
git add maestro-proto/src/main/proto/maestro_android.proto
git commit -m "feat(gestures): add performGesture gRPC RPC to android proto"
```

---

### Task 7: maestro-android on-device handler

**Files:**
- Modify: `maestro-android/src/androidTest/java/dev/mobile/maestro/MaestroDriverService.kt` (add a `performGesture` service method mirroring the existing `tap` method's structure: `StreamObserver` response, try/catch, `uiDevice`)

- [ ] **Step 1: Implement the handler**

```kotlin
// in class Service(...) — mirror the existing tap() method
override fun performGesture(
    request: MaestroAndroid.GestureRequest,
    responseObserver: StreamObserver<MaestroAndroid.GestureResponse>,
) {
    // Build one PointerCoords[] per pointer, sampled from keyframes (UiAutomator interpolates).
    val touches = request.pointersList.map { pointer ->
        pointer.keyframesList.map { kf ->
            android.view.MotionEvent.PointerCoords().apply {
                x = kf.x.toFloat(); y = kf.y.toFloat(); pressure = 1f; size = 1f
            }
        }.toTypedArray()
    }.toTypedArray()

    // segments param: number of interpolation steps; scale by total points for smoothness.
    val ok = uiDevice.performMultiPointerGesture(*touches)
    if (!ok) android.util.Log.w("Maestro", "performMultiPointerGesture returned false")

    responseObserver.onNext(MaestroAndroid.gestureResponse {})
    responseObserver.onCompleted()
}
```

If `performMultiPointerGesture` requires each pointer array to be the SAME length (it does — it steps them in lockstep), normalize all pointer arrays to the max length by repeating the last `PointerCoords` (add a small `padTo(maxLen)` helper). Single-pointer gestures (4 of the 5 composites) are unaffected.

- [ ] **Step 2: Build the instrumentation APK**

Run: `./gradlew :maestro-android:assembleAndroidTest`
Expected: BUILD SUCCESSFUL. The gradle `copyMaestroServer` finalizer updates the checked-in `maestro-server.apk` + `maestro-android-source.sha256`.

- [ ] **Step 3: Commit (includes regenerated APK artifacts)**

```bash
git add maestro-android maestro-android/.../maestro-server.apk maestro-android/.../maestro-android-source.sha256
git commit -m "feat(gestures): implement performGesture on-device via performMultiPointerGesture"
```

---

### Task 8: AndroidDriver.performGesture

**Files:**
- Modify: `maestro-client/src/main/java/maestro/drivers/AndroidDriver.kt` (add override near `tap` at line 265; add `MULTITOUCH` in `capabilities()` at line 774)

- [ ] **Step 1: Implement host call**

```kotlin
override fun performGesture(pointers: List<PointerPath>) {
    metrics.measured("operation", mapOf("command" to "performGesture")) {
        runDeviceCall("performGesture") {
            blockingStubWithTimeout.performGesture(
                gestureRequest {
                    this.pointers.addAll(pointers.map { p ->
                        gesturePointer {
                            pointerId = p.pointerId
                            keyframes.addAll(p.keyframes.map { k ->
                                gestureKeyframe { timeMs = k.timeMs; x = k.point.x; y = k.point.y }
                            })
                        }
                    })
                }
            ) ?: throw IllegalStateException("performGesture response can't be null")
        }
    }
}
```

In `capabilities()` add `Capability.MULTITOUCH` to the returned list.

- [ ] **Step 2: Compile**

Run: `./gradlew :maestro-client:compileKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git add maestro-client/src/main/java/maestro/drivers/AndroidDriver.kt
git commit -m "feat(gestures): AndroidDriver.performGesture + MULTITOUCH capability"
```

---

### Task 9: Real-device smoke

**Files:**
- Create: `e2e/workspaces/gestures/.maestro/pinch_drag.yaml` (a tiny flow exercising `pinch` + `dragAndDrop` on a real app)

- [ ] **Step 1: Write a smoke flow** against a known app with a zoomable/draggable surface (e.g. a maps or photos screen). Use the new YAML keys.

- [ ] **Step 2: Build the CLI and run on the connected Android device**

Run: `./gradlew :maestro-cli:installDist && maestro-cli/build/install/maestro/bin/maestro --device AKC7N18320011327 test e2e/workspaces/gestures/.maestro/pinch_drag.yaml`
Expected: flow completes; pinch/drag visibly happen on the device.

- [ ] **Step 3: Commit**

```bash
git add e2e/workspaces/gestures
git commit -m "test(gestures): real-device smoke flow for pinch + dragAndDrop"
```

---

## Self-review notes

- **Spec coverage:** Layer 0 (Task 1), Layer 1 geometry (Task 2), Layer 2 core+commands (Tasks 3–5), capability/degradation (Task 1 default + Task 8 declare), determinism/waitForAppToSettle (Task 3), FakeDriver tests (Tasks 1,3,5), Android proto/handler/driver (Tasks 6–8), real-device smoke (Task 9). All 10 acceptance criteria mapped.
- **Toolchain risk** is isolated to Phase B; Phase A is independently green.
- **Known follow-ups (not in this plan):** iOS/Harmony/Web `performGesture`; raw-MotionEvent precise timing; the `/* mirror SwipeCommand */` interface-method bodies in Task 4 must be filled from the real `Command` interface at implementation time (do not ship the comment).
