# HarmonyOS (NEXT) Platform Support — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a first-class `HarmonyOS` platform to Maestro that runs YAML flows on HarmonyOS NEXT devices/emulators, aligned with the Android capability set.

**Architecture:** A new JVM-side `HarmonyDriver` implements the existing `maestro.Driver` interface. It talks to the device over **three legs**: (1) the `uitest` daemon socket (`uitest start-daemon` over an `hdc fport` tunnel) for the interaction hot path, (2) `hdc shell uitest dumpLayout/screenCap` CLI for the view tree and screenshots (there is **no JS API** to dump the full hierarchy), and (3) `hdc shell aa/bm/...` for app lifecycle and system capabilities. No on-device HAP agent is built; we reuse the system `uitest`. No Python/Node sidecar — everything is Kotlin to preserve the single fat-jar distribution.

**Tech Stack:** Kotlin/JVM, Gradle, JUnit 5 + Google Truth + MockK (existing test stack), `hdc` (HarmonyOS Device Connector), arkXTest `uitest`. Protocol reference (not a code dependency): `hmdriver2`. Authoritative API source: OpenHarmony `interface_sdk-js` `@ohos.UiTest.d.ts`.

---

## How to use this document (multi-agent execution model)

This plan is decomposed into **phases (P0–P8)**. **Each phase is the responsibility of one agent.** A phase is self-contained: it lists its input dependencies, the exact files it owns, its tasks (with TDD steps and real code), its verification commands, and a **Definition of Done (DoD)** that the reviewing agent checks before the next phase starts.

**Dependency / parallelism graph:**

```
P0 (PoC gate, BLOCKS everything) ──► P1 (platform model)  ─┐
                                 └──► P2 (driver skeleton) ─┤
                                                            ├─► P3 (read path) ─► P4 (CLI/session wiring)
                                                            │                          │
                                                            │            ┌─────────────┼─────────────┐
                                                            │            ▼             ▼             ▼
                                                            │         P5 (write    P6 (app       P7 (system
                                                            │          interaction) lifecycle)    caps + degrade)
                                                            │            └─────────────┼─────────────┘
                                                            └───────────────────────► P8 (MCP + e2e + docs)
```

- **P0 must finish first** and produce `docs/superpowers/plans/harmony-device-facts.md`. Every later phase that touches the device cites that file. **Do not write device-protocol code from assumptions in this plan — replace fixtures/commands with P0's verified facts.**
- **P1 and P2 can run in parallel** after P0 (P1 is pure host model; P2 is driver skeleton + connection layer).
- **P5, P6, P7 can run in parallel** after P4 (they implement disjoint sets of `Driver` methods).

**Shared contract for `Driver` methods (read this before P3/P5/P6/P7):** Every method is implemented against one of the three legs. When a capability has no HarmonyOS equivalent, **do not silently no-op** (except where this plan explicitly says to). Instead throw `UnsupportedOperationException("HarmonyDriver: <method> not supported")` and ensure it is NOT advertised in `capabilities()`. The per-method mapping is the spec table in each phase.

**Conventions:**
- Bundle name = HarmonyOS app identifier (the `appId` in flows maps to a HarmonyOS `bundleName`).
- New package root for driver internals: `maestro.harmony` under `maestro-client/src/main/java/`.
- Commit after every task. Branch: `feat/harmonyos-support` (create once, in P1 Task 0).

---

## Verification model (read before ANY implementing phase)

Maestro's own drivers have almost no unit tests: `AndroidDriver` has **none**, `IOSDriver` only tests exception translation, and `mapHierarchy` (Android's XML→TreeNode) has **zero** unit coverage. Correctness is actually proven by two existing mechanisms — and HarmonyDriver MUST plug into them, not just emit-and-mock:

- **`maestro-test/IntegrationTest`** — 140+ YAML flows run against `FakeDriver`; proves Orchestra command *semantics*. It builds synthetic UI state, so a real driver cannot run against it. HarmonyDriver does NOT use this.
- **e2e flows** (`e2e/`, run via `./run_tests android` in `.github/workflows/test-e2e.yaml`) — real device, real app. **This is the alignment proof:** the SAME `demo_app` flows that pass on Android must pass on HarmonyOS.

Every implementing phase therefore produces tests in FOUR layers, in increasing strength. **L2 alone is NEVER sufficient** — `uiInput click 50 50` being emitted does not prove a tap landed.

| Layer | What it tests | Proves | Where / how |
|---|---|---|---|
| **L1 pure-logic unit** | parser, keymap, swipe-coord math, bounds & launchArg serialization | deterministic logic is correct | `:maestro-client:test` (no device) |
| **L2 command-contract (MockK)** | each Driver method emits the exact hdc/uitest command | "we call the right command" — regression guard, NOT a behavior proof | `:maestro-client:test` (no device) |
| **L3 device assertion** (real device — AVAILABLE NOW) | execute-then-read-back on the connected device | the command actually produced the effect | JUnit tests tagged `@Tag("harmony-device")`, opt-in, run locally / on a Harmony CI runner |
| **L4 e2e alignment** | the Android `demo_app` flow set, run against HarmonyDriver | behavior matches Android flow-for-flow | `e2e/run_tests harmony` |

**Rule:** every capability needs at least L1 (if it is pure logic) OR L3 (if it touches the device). A method whose only test is L2 is considered UNVERIFIED.

## Android alignment baseline (audited from AndroidDriver — this is the bar)

"Aligned with Android" means matching Android's **real** behavior, not an idealized surface. Audit of `AndroidDriver`:

- **REAL on Android → HarmonyDriver MUST implement to align:** `launchApp` (with typed launchArguments: Boolean/Int/Double/Long/String), `stopApp`, `killApp`, `clearAppState`, `setPermissions` (semantic names — camera/location/contacts/storage/microphone/notifications/phone/sms/bluetooth/calendar/medialibrary + `"all"`; values `allow`/`deny`/`unset`), `openLink`, `addMedia`, `setLocation`, `setOrientation`, `setProxy`/`resetProxy`, `setAirplaneMode`/`isAirplaneModeEnabled`, `startScreenRecording`, `isKeyboardVisible`, `hideKeyboard`, `eraseText` (**deletes N chars**, not clear-all), all `swipe` overloads (**exact screen-ratio coords, see P5**), `tap`/`longPress`/`pressKey`/`backPress`/`inputText`, `contentDescriptor`, `takeScreenshot`, `deviceInfo`, `waitForAppToSettle`, `waitUntilScreenIsStatic`.
- **NOOP on Android → HarmonyDriver matches by also no-op'ing:** `clearKeychain()` (no-op); `isUnicodeInputSupported()` returns **`false`**.

A capability may DEGRADE (throw `UnsupportedOperationException`) ONLY if P0 proves HarmonyOS has no platform mechanism for it. Every such gap is an explicit, documented misalignment recorded in the capability matrix — never a default choice.

---

# P0 — Device PoC & Protocol Recon (GATE)

**Agent role:** Recon. **Depends on:** nothing. **Blocks:** all other phases.

**Objective:** Establish, from a real HarmonyOS NEXT device/emulator, the ground-truth facts the driver depends on, BEFORE any Maestro code is written. No repo changes in this phase except the facts document.

**Files:**
- Create: `docs/superpowers/plans/harmony-device-facts.md`

### Task 0.1: Confirm device connectivity and tooling

- [ ] **Step 1: List devices**

Run:
```bash
hdc list targets
```
Expected: at least one online device/emulator id. Record it.

- [ ] **Step 2: Confirm uitest is present and versioned**

Run:
```bash
hdc shell uitest --version
hdc shell uitest help
```
Expected: a version string and a help listing that includes `dumpLayout`, `screenCap`, `uiInput`, `uiRecord`, `start-daemon`. Record the exact subcommand syntax verbatim into the facts doc.

### Task 0.2: Capture the view hierarchy and verify field coverage (CRITICAL GATE)

- [ ] **Step 1: Dump layout**

Run:
```bash
hdc shell uitest dumpLayout -p /data/local/tmp/h.json
hdc file recv /data/local/tmp/h.json ./harmony-hierarchy-sample.json
```
Try both `-i` and `-a` variants; record which flag yields which fields.

- [ ] **Step 2: Verify required fields exist**

Open `harmony-hierarchy-sample.json`. Confirm each node exposes the data Maestro selectors need, and record the EXACT JSON key names for each:

| Maestro `TreeNode` need | Required HarmonyOS field (record exact key) |
|---|---|
| bounds (pixel rect) | e.g. `bounds` / `rect` → record format `[x1,y1][x2,y2]` or `{left,top,right,bottom}` |
| text | `text` |
| accessibility text | `description` / `accessibilityText` |
| resource id | `id` / `key` |
| type/class | `type` |
| enabled | `enabled` |
| clickable | `clickable` |
| focused | `focused` |
| checked | `checked` |
| selected | `selected` |
| scrollable | `scrollable` |
| children array | `children` |

**GATE CRITERION:** bounds + text + type + at least one stable id-like field + children MUST be present. If bounds is missing, the entire approach is blocked — escalate to the human before proceeding.

- [ ] **Step 3: Record the JSON shape** verbatim (a 2-level excerpt) into the facts doc — this becomes the parser test fixture in P3.

### Task 0.3: Verify interaction and screenshot CLIs

- [ ] **Step 1: Screenshot**

Run:
```bash
hdc shell uitest screenCap -p /data/local/tmp/s.png
hdc file recv /data/local/tmp/s.png ./s.png
```
Expected: a valid PNG. Record exact flag syntax and whether output is PNG.

- [ ] **Step 2: uiInput interactions**

Run (record exact arg order/syntax that works on this build):
```bash
hdc shell uitest uiInput click 500 1000
hdc shell uitest uiInput swipe 500 1500 500 500 600
hdc shell uitest uiInput text 500 1000 "hello"
hdc shell uitest uiInput keyEvent Back
hdc shell uitest uiInput keyEvent Home
```
Record which succeed and their exact syntax/keycodes.

### Task 0.4: Probe the daemon protocol

- [ ] **Step 1: Start daemon and forward a port**

Run:
```bash
hdc shell uitest start-daemon &
hdc fport tcp:8012 tcp:8012   # record actual port uitest daemon listens on
```
- [ ] **Step 2: Inspect the protocol** — read hmdriver2's source for the request/response envelope (method names like `Driver.click`, `Driver.captureLayout`, `Component.*`, the JSON-RPC framing, and the session/handshake). Record: port, framing (length-prefixed? newline-delimited?), an example request and response, and how a session is created. If daemon probing is inconclusive, record that P5 will fall back to the CLI leg for interactions.

### Task 0.5: Probe system/sidecar commands

- [ ] **Step 1: App lifecycle** — record working syntax for:
```bash
hdc shell aa start -b <bundle> -a <ability>     # launchApp
hdc shell aa force-stop <bundle>                # stopApp/killApp
hdc shell bm clean -n <bundle> -d               # clearAppState (data)
hdc shell bm clean -n <bundle> -c               # clear cache
hdc shell aa start -U <uri>                     # openLink
hdc shell bm dump -n <bundle>                   # how to discover main ability for launchApp
```
- [ ] **Step 2: Capabilities probe — these are REAL on Android, so the goal is to FIND the HarmonyOS equivalent, not to confirm absence.** For each, record a working command (try the listed candidates, search HarmonyOS docs / hmdriver2 / awesome-hdc), and ONLY if genuinely none exists, record "GAP — no platform mechanism":
  - set mock location (Android grants mock-location perms + mocks via provider) — candidates: HarmonyOS `geoLocationManager` mock, `hdc shell` location cmd
  - set screen orientation (Android `settings put system user_rotation 0..3`) — candidates: uitest `setDisplayRotation` (the `DisplayRotation` enum exists in `@ohos.UiTest`), `param set`/`hdc` rotation
  - airplane mode (Android `cmd connectivity airplane-mode enable/disable`) — candidate: `hdc shell` connectivity cmd
  - http proxy (Android `settings put global http_proxy host:port`) — candidate: HarmonyOS global proxy setting via `hdc shell`
  - screen recording (Android async `screenrecord` + pull) — candidate: HarmonyOS screen-record cmd via `hdc shell`
  - IME / keyboard visibility — capture a `dumpLayout` WITH the soft keyboard open and record the IME node's `type`/`id` signature (Android detects keyboard by substring-matching the IME id in the serialized hierarchy; Harmony will do the same).
  - launchApp arguments — record how `aa start` accepts parameters (`-p`? key/value flags?), since Android passes typed launch arguments.
  These results drive P7's implement-vs-document-gap decisions.

**DoD (P0):**
- `harmony-device-facts.md` exists and fills every "record" above with verbatim commands/output.
- The hierarchy GATE criterion passed (bounds+text+type+id+children present).
- Daemon protocol is documented OR explicitly marked "CLI-only fallback for P5".
- **Deliverable handed to all later phases:** the facts doc. No production code yet.

---

# P1 — Platform Model & Locale Skeleton

**Agent role:** Core-Model. **Depends on:** P0. **Blocks:** P4. **Parallel with:** P2.

**Objective:** Introduce `Platform.HARMONY`, `DeviceSpec.Harmony`, `Device` support, and wire all locale `when` branches. Pure host-side; fully unit-testable, no device needed.

**Files:**
- Modify: `maestro-client/src/main/java/maestro/device/Platform.kt`
- Modify: `maestro-client/src/main/java/maestro/device/DeviceSpec.kt:33-105`
- Create: `maestro-client/src/main/java/maestro/device/locale/HarmonyLocale.kt`
- Modify: `maestro-client/src/main/java/maestro/device/locale/DeviceLocale.kt` (5 `when` blocks at lines 35,58,69,81,90)
- Modify: `maestro-client/src/main/java/maestro/utils/LocaleUtils.kt:227-245`
- Test: `maestro-client/src/test/.../device/PlatformTest.kt`, `DeviceSpecHarmonyTest.kt`

### Task 1.0: Branch

- [ ] **Step 1:** `git checkout -b feat/harmonyos-support`

### Task 1.1: Add HARMONY to Platform enum

- [ ] **Step 1: Write failing test**

Create `maestro-client/src/test/java/maestro/device/PlatformTest.kt`:
```kotlin
package maestro.device

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class PlatformTest {
    @Test
    fun `fromString resolves HarmonyOS case-insensitively`() {
        assertThat(Platform.fromString("HarmonyOS")).isEqualTo(Platform.HARMONY)
        assertThat(Platform.fromString("harmonyos")).isEqualTo(Platform.HARMONY)
    }
}
```

- [ ] **Step 2: Run, verify it fails**

Run: `./gradlew :maestro-client:test --tests "maestro.device.PlatformTest"`
Expected: FAIL — `HARMONY` unresolved.

- [ ] **Step 3: Implement** — edit `Platform.kt`:
```kotlin
enum class Platform(val description: String) {
    ANDROID("Android"),
    IOS("iOS"),
    WEB("Web"),
    HARMONY("HarmonyOS");
    // ...companion unchanged
}
```

- [ ] **Step 4: Run, verify PASS.** `./gradlew :maestro-client:test --tests "maestro.device.PlatformTest"`
- [ ] **Step 5: Commit.** `git commit -am "feat(harmony): add Platform.HARMONY"`

### Task 1.2: Create HarmonyLocale

- [ ] **Step 1:** Create `maestro-client/src/main/java/maestro/device/locale/HarmonyLocale.kt`, mirroring `AndroidLocale`'s public surface (`fromString`, `all`, `allCodes`, `find`, `code`, `languageCode`, `countryCode`). Read `AndroidLocale.kt` and replicate its shape. Minimal viable set: `EN_US`, `ZH_CN`. (HarmonyOS uses BCP-47 `zh-Hans-CN` style; record the device's accepted format from P0 if locale-setting is in scope, otherwise default `en_US`.)
- [ ] **Step 2:** Add a unit test asserting `HarmonyLocale.fromString("en_US").code == "en_US"`. Run, fail, implement, pass, commit.

### Task 1.3: Add DeviceSpec.Harmony

- [ ] **Step 1: Write failing test** `DeviceSpecHarmonyTest.kt`:
```kotlin
@Test fun `harmony spec has sane defaults`() {
    val s = DeviceSpec.Harmony.DEFAULT
    assertThat(s.platform).isEqualTo(Platform.HARMONY)
    assertThat(s.deviceName).startsWith("Maestro_HARMONY_")
}
```
- [ ] **Step 2: Run, fail.**
- [ ] **Step 3: Implement** — add to `DeviceSpec.kt`. Add the subtype registration (line 33-38 block):
```kotlin
@JsonSubTypes(
  JsonSubTypes.Type(DeviceSpec.Android::class, name = "ANDROID"),
  JsonSubTypes.Type(DeviceSpec.Ios::class, name = "IOS"),
  JsonSubTypes.Type(DeviceSpec.Web::class, name = "WEB"),
  JsonSubTypes.Type(DeviceSpec.Harmony::class, name = "HARMONY"),
)
```
And add the subclass (after `Web`):
```kotlin
    data class Harmony(
        override val model: String,
        override val os: String,
        override val locale: HarmonyLocale = HarmonyLocale.EN_US,
    ) : DeviceSpec() {
        init {
            require(model.isNotBlank()) { "DeviceSpec.Harmony: model cannot be blank" }
            require(os.isNotBlank()) { "DeviceSpec.Harmony: os cannot be blank" }
        }

        override val platform = Platform.HARMONY
        override val osVersion: Int get() = os.removePrefix("harmony-").toIntOrNull() ?: 0
        override val deviceName: String get() = "Maestro_HARMONY_${model}_${os}"

        companion object {
            val DEFAULT: Harmony = Harmony(model = "harmony_phone", os = "harmony-5")
        }
    }
```
- [ ] **Step 4: Run, pass. Step 5: Commit.**

### Task 1.4: Wire the 5 DeviceLocale when-branches + LocaleUtils

- [ ] **Step 1:** In `DeviceLocale.kt`, add a `Platform.HARMONY ->` clause delegating to `HarmonyLocale` in each of the 5 `when(platform)` blocks (lines 35, 58, 69, 81, 90). In `LocaleUtils.kt:227-245` add the `Platform.HARMONY` validation clause (mirror Android's).
- [ ] **Step 2:** Compile the whole module — `when` is exhaustive over the enum, so a missing branch is a COMPILE ERROR (this is your safety net): `./gradlew :maestro-client:compileKotlin`. Expected: PASS (no "when must be exhaustive" errors).
- [ ] **Step 3:** Run `./gradlew :maestro-client:test`. Commit.

**DoD (P1):**
- `Platform.HARMONY`, `DeviceSpec.Harmony`, `HarmonyLocale` exist; `DeviceSpec` JSON round-trips with `"platform":"HARMONY"`.
- `./gradlew :maestro-client:compileKotlin` passes (proves all `when(platform)` in maestro-client are exhaustive again).
- New unit tests pass.
- **Deliverable:** the model types every other phase references.

---

# P2 — HarmonyDriver Skeleton + Connection Layer

**Agent role:** Driver-Core. **Depends on:** P0 (facts). **Blocks:** P3. **Parallel with:** P1.

**Objective:** Stand up `HarmonyDriver` implementing the full `Driver` interface (every method present, unimplemented ones throw), the `hdc` connection/transport layer, and the `Maestro.harmony()` factory. No real device behavior yet beyond connect/disconnect.

**Files:**
- Create: `maestro-client/src/main/java/maestro/harmony/HdcClient.kt`
- Create: `maestro-client/src/main/java/maestro/harmony/UiTestCli.kt`
- Create: `maestro-client/src/main/java/maestro/drivers/HarmonyDriver.kt`
- Modify: `maestro-client/src/main/java/maestro/Maestro.kt:674-719` (add `harmony()` factory)
- Test: `maestro-client/src/test/.../drivers/HarmonyDriverTest.kt`

### Task 2.1: HdcClient (transport leg 3 + tunneling)

- [ ] **Step 1: Write failing test** — using MockK, assert `HdcClient.shell("echo hi")` invokes the hdc binary with `["hdc","-t","<serial>","shell","echo hi"]`. Model the test on `IOSDriverTest.kt`'s MockK style.
- [ ] **Step 2: Run, fail.**
- [ ] **Step 3: Implement** `HdcClient.kt` — a thin wrapper over `ProcessBuilder` providing:
```kotlin
class HdcClient(private val serial: String, private val hdcPath: String = "hdc") {
    fun shell(command: String): String              // hdc -t serial shell <command>
    fun exec(vararg args: String): String           // hdc -t serial <args...>
    fun fileRecv(remote: String, local: java.io.File)// hdc -t serial file recv
    fun fileSend(local: java.io.File, remote: String)// hdc -t serial file send
    fun forward(localPort: Int, remotePort: Int)     // hdc -t serial fport tcp:l tcp:r
    fun killForward(localPort: Int, remotePort: Int)
    companion object { fun listTargets(hdcPath: String = "hdc"): List<String> } // parse `hdc list targets`
}
```
Use exact arg/flag syntax recorded in P0. Capture stdout+stderr, throw `MaestroException`-style error on nonzero exit.
- [ ] **Step 4: Run, pass. Step 5: Commit.**

### Task 2.2: UiTestCli (read/screenshot/interaction CLI leg 2)

- [ ] **Step 1:** Implement `UiTestCli.kt` wrapping `HdcClient` with the verbatim P0 commands:
```kotlin
class UiTestCli(private val hdc: HdcClient) {
    fun dumpLayout(): String          // dump to /data/local/tmp + file recv, return JSON text
    fun screenCap(): ByteArray        // screenCap to /data/local/tmp/*.png + recv bytes
    fun uiInputClick(x: Int, y: Int)
    fun uiInputLongClick(x: Int, y: Int)
    fun uiInputSwipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long)
    fun uiInputText(x: Int, y: Int, text: String)
    fun uiInputKey(keyName: String)   // Back/Home/etc. mapping built in P5
}
```
- [ ] **Step 2:** Unit-test each method's emitted command string with MockK (no device). Fail → implement → pass → commit.

### Task 2.3: HarmonyDriver skeleton (all 38 interface methods)

- [ ] **Step 1: Write failing test** `HarmonyDriverTest.kt`:
```kotlin
@Test fun `name and connection lifecycle`() {
    val hdc = mockk<HdcClient>(relaxed = true)
    val driver = HarmonyDriver(hdc, hostPort = 8012)
    assertThat(driver.name()).contains("Harmony")
    driver.open(); driver.close()
    verify { hdc.forward(8012, any()) }
}

@Test fun `unimplemented capability throws, not silently passes`() {
    val driver = HarmonyDriver(mockk(relaxed = true))
    org.junit.jupiter.api.assertThrows<UnsupportedOperationException> { driver.setProxy("h", 1) }
}
```
- [ ] **Step 2: Run, fail.**
- [ ] **Step 3: Implement** `HarmonyDriver.kt` — class implementing `Driver`. Constructor `(private val hdc: HdcClient, private val hostPort: Int = 8012, private val uiTest: UiTestCli = UiTestCli(hdc))`. Implement:
  - `name()` → `"HarmonyOS Driver (${hdc serial})"`
  - `open()` → **P0 FACT: bare `uitest start-daemon` does NOT open port 8012** — it needs hmdriver2's native `agent.so` pushed to `/data/local/tmp/agent.so` first. So for the CLI-backbone path, `open()` just verifies connectivity (`hdc list targets`) and sets `open=true`; the daemon (port 8012, newline-delimited JSON, `Driver.create` handshake) is built ONLY if the daemon leg is needed (setOrientation / cleaner gestures — see GAP decision). Do NOT block `open()` on the daemon.
  - `close()` → `hdc.killForward(...)`, close daemon connection, `open=false`.
  - `isShutdown()` → `!open`.
  - `capabilities()` → `emptyList()` for now (phases add entries as they land real impls).
  - `queryOnDeviceElements(...)` → keep the interface default (`listOf()`).
  - `setAndroidChromeDevToolsEnabled(...)` → keep default (`Unit`).
  - `clearKeychain()` → `Unit` with a `LOGGER.debug` (HarmonyOS has no keychain — the ONE sanctioned no-op).
  - **Every other method** → `throw UnsupportedOperationException("HarmonyDriver: <method> not yet implemented")`. P3/P5/P6/P7 replace these.
- [ ] **Step 4: Run, pass. Step 5: Commit.**

### Task 2.4: Maestro.harmony() factory

- [ ] **Step 1: Implement** — add to `Maestro.kt` companion (after `android(...)`, line ~693):
```kotlin
        fun harmony(driver: Driver, openDriver: Boolean = true): Maestro {
            if (openDriver) {
                driver.open()
            }
            return Maestro(driver)
        }
```
- [ ] **Step 2:** Add a test asserting `Maestro.harmony(fakeDriver, openDriver = true)` calls `driver.open()` (MockK verify). Fail → already implemented → pass → commit.

**DoD (P2):**
- `HarmonyDriver` compiles as a complete `Driver` implementation; `./gradlew :maestro-client:compileKotlin` passes.
- Connection layer unit-tested with MockK (no device).
- Unimplemented methods throw `UnsupportedOperationException` (verified by test); only `clearKeychain` no-ops.
- **Deliverable:** `HarmonyDriver`, `HdcClient`, `UiTestCli`, `Maestro.harmony()` — the surfaces P3–P7 fill in.

---

# P3 — Read Path: hierarchy + screenshot + deviceInfo (MILESTONE)

**Agent role:** Hierarchy. **Depends on:** P0, P2. **Blocks:** P4.

**Objective:** Implement `contentDescriptor()`, `takeScreenshot()`, `deviceInfo()` so the device is observable. This is the feasibility milestone: after P4 wires it, `maestro print-hierarchy`/`studio` will render a HarmonyOS screen.

**Files:**
- Create: `maestro-client/src/main/java/maestro/harmony/HarmonyHierarchyParser.kt`
- Modify: `maestro-client/src/main/java/maestro/drivers/HarmonyDriver.kt`
- Test: `maestro-client/src/test/.../harmony/HarmonyHierarchyParserTest.kt`
- Test fixture: `maestro-client/src/test/resources/harmony/hierarchy-sample.json` (← copy P0's `harmony-hierarchy-sample.json` verbatim)

### Task 3.1: dumpLayout JSON → TreeNode parser (model on AndroidDriver.mapHierarchy)

- [ ] **Step 1: Add the real fixture** — copy P0's captured `harmony-hierarchy-sample.json` into `src/test/resources/harmony/`. This is the source of truth; the example below illustrates the EXPECTED shape — **reconcile field names with the fixture.**

Illustrative fixture shape (replace keys with P0's actual keys):
```json
{
  "attributes": {"type":"root","bounds":"[0,0][1080,2340]"},
  "children": [
    {"attributes":{"type":"Button","text":"Next","id":"btn_next",
      "bounds":"[40,100][200,180]","enabled":"true","clickable":"true",
      "checked":"false","focused":"false","selected":"false"},
      "children":[]}
  ]
}
```

- [ ] **Step 2: Write failing test** `HarmonyHierarchyParserTest.kt`:
```kotlin
@Test fun `parses sample into TreeNode with selector fields`() {
    val json = this::class.java.getResource("/harmony/hierarchy-sample.json")!!.readText()
    val tree = HarmonyHierarchyParser().parse(json)
    val button = tree.aggregate().first { it.attributes["text"] == "Next" }
    assertThat(button.attributes["resource-id"]).isEqualTo("btn_next")
    assertThat(button.attributes["bounds"]).isEqualTo("[40,100][200,180]")
    assertThat(button.clickable).isTrue()
    assertThat(button.enabled).isTrue()
}
```

- [ ] **Step 3: Run, fail.**

- [ ] **Step 4: Implement** `HarmonyHierarchyParser.kt`. Parse JSON (Jackson, already a dependency) and map each node to `maestro.TreeNode`, normalizing HarmonyOS keys to the SAME `attributes` keys AndroidDriver uses (so selectors/Studio work unchanged): map HarmonyOS text→`text`, description→`accessibilityText`, id/key→`resource-id`, type→`class`, bounds→`bounds` (convert to `[x1,y1][x2,y2]` string if device emits `{left,top,right,bottom}`), and set the typed booleans `clickable/enabled/focused/checked/selected`. Mirror the structure of `AndroidDriver.mapHierarchy` (maestro-client/.../AndroidDriver.kt:1026-1113):
```kotlin
class HarmonyHierarchyParser(private val mapper: ObjectMapper = jacksonObjectMapper()) {
    fun parse(json: String): TreeNode = toTreeNode(mapper.readTree(json))

    private fun toTreeNode(node: JsonNode): TreeNode {
        val a = node.get("attributes") ?: node // tolerate flat or nested per P0 shape
        val attrs = mutableMapOf<String, String>()
        a.get("text")?.let { attrs["text"] = it.asText() }
        a.get("description")?.let { attrs["accessibilityText"] = it.asText() }
        (a.get("id") ?: a.get("key"))?.let { attrs["resource-id"] = it.asText() }
        a.get("type")?.let { attrs["class"] = it.asText() }
        a.get("bounds")?.let { attrs["bounds"] = normalizeBounds(it) }
        a.get("enabled")?.let { attrs["enabled"] = it.asText() }
        a.get("clickable")?.let { attrs["clickable"] = it.asText() }
        a.get("scrollable")?.let { attrs["scrollable"] = it.asText() }
        val children = node.get("children")?.map { toTreeNode(it) } ?: emptyList()
        return TreeNode(
            attributes = attrs,
            children = children,
            clickable = a.get("clickable")?.asBoolean(),
            enabled = a.get("enabled")?.asBoolean(),
            focused = a.get("focused")?.asBoolean(),
            checked = a.get("checked")?.asBoolean(),
            selected = a.get("selected")?.asBoolean(),
        )
    }
    private fun normalizeBounds(n: JsonNode): String { /* per P0 format */ ... }
}
```
- [ ] **Step 5: Run, pass. Step 6: Commit.**

### Task 3.2: HarmonyDriver.contentDescriptor()

- [ ] **Step 1: Write failing test** — MockK `UiTestCli.dumpLayout()` to return the fixture text; assert `driver.contentDescriptor()` returns a tree containing the "Next" node.
- [ ] **Step 2: Run, fail.**
- [ ] **Step 3: Implement** — replace the stub:
```kotlin
override fun contentDescriptor(excludeKeyboardElements: Boolean): TreeNode {
    val json = uiTest.dumpLayout()
    val tree = hierarchyParser.parse(json)
    return if (excludeKeyboardElements) tree.excludeKeyboardElements() ?: tree else tree
}
```
- [ ] **Step 4: Run, pass. Step 5: Commit.**

### Task 3.3: takeScreenshot() and deviceInfo()

- [ ] **Step 1:** Implement `takeScreenshot(out, compressed)` → `out.write(uiTest.screenCap().toByteString())` (use okio `Sink`; mirror how AndroidDriver writes to `Sink`). Implement `deviceInfo()` → parse screen size from P0's command (record exact command, e.g. from dumpLayout root bounds or `hdc shell hidumper`); return `DeviceInfo(platform = Platform.HARMONY, widthPixels, heightPixels, widthGrid = widthPixels, heightGrid = heightPixels)`.
- [ ] **Step 2:** Update `capabilities()` to return `listOf(Capability.FAST_HIERARCHY)` only if dumpLayout latency is acceptable (P0 timing); otherwise `emptyList()`.
- [ ] **Step 3:** Unit-test both with MockK. Fail → implement → pass → commit.

### Task 3.4: Manual device smoke (no code)

- [ ] **Step 1:** With a real device, run a tiny Kotlin main or a temporary test (tagged, not committed) that builds `HarmonyDriver`, opens it, and prints `contentDescriptor()`. Confirm the live tree matches the on-screen app. Record result in the phase notes.

**DoD (P3):**
- `contentDescriptor`, `takeScreenshot`, `deviceInfo` implemented and unit-tested against the real P0 fixture.
- Parser normalizes to Android-compatible `attributes` keys (selectors work unchanged).
- Manual smoke confirms a live HarmonyOS hierarchy is readable.
- **Deliverable:** an observable HarmonyOS device — the contract P4 exposes through the CLI.

---

# P4 — Session + CLI Wiring

**Agent role:** CLI-Wiring. **Depends on:** P1, P3. **Blocks:** P5, P6, P7, P8.

**Objective:** Make `maestro test|studio|print-hierarchy --platform HarmonyOS` select a Harmony device and instantiate `HarmonyDriver`. Wire device listing/starting and all CLI platform branches.

**Files:**
- Modify: `maestro-cli/.../session/MaestroSessionManager.kt` (selectDevice:139, createMaestro when:210, add createHarmony, SelectedDevice:457)
- Modify: `maestro-client/.../device/DeviceService.kt` (startDevice when:37, listDevices:154, add listHarmonyDevices)
- Modify: `maestro-cli/.../command/StartDeviceCommand.kt:95` (when parsedPlatform)
- Modify: `maestro-cli/.../device/PickDeviceView.kt:32` (when selectedPlatform)
- Modify: `maestro-cli/.../device/DeviceCreateUtil.kt:16` (when deviceSpec)
- Test: `maestro-cli/src/test/.../session/HarmonySessionTest.kt`

### Task 4.1: listHarmonyDevices + listDevices

- [ ] **Step 1: Write failing test** — MockK/abstract `HdcClient.listTargets()` to return one serial; assert `DeviceService.listHarmonyDevices()` yields one `Device.Connected` with `platform == HARMONY`.
- [ ] **Step 2: Run, fail.**
- [ ] **Step 3: Implement** `listHarmonyDevices()` in `DeviceService.kt` modeled on `listAndroidDevices` (line 183). P0 format: parse `hdc list targets -v` (tab-separated: `serial`, `connType` USB/TCP, `state`, `host`); filter out the literal `[Empty]` line; `connType==USB` → `DeviceType.REAL`, `TCP`+loopback → `DeviceType.EMULATOR`. Map each serial to:
```kotlin
Device.Connected(
    instanceId = serial,
    description = "HarmonyOS device $serial",
    platform = Platform.HARMONY,
    deviceType = Device.DeviceType.REAL, // EMULATOR if serial matches emulator pattern from P0
    deviceSpec = DeviceSpec.Harmony.DEFAULT,
)
```
Add it to `listDevices` (line 154): `... + listHarmonyDevices(host, port) + ...`.
- [ ] **Step 4:** Add the `Platform.HARMONY ->` branch to `startDevice` `when` (line 37) — for now, for a `Device.AvailableForLaunch` Harmony device, return a `Device.Connected` (emulator auto-launch via P0's emulator command if available; otherwise require an already-running device and throw a clear `DeviceError` if none). Keep exhaustiveness.
- [ ] **Step 5: Run, pass. Commit.**

### Task 4.2: createHarmony + session wiring

- [ ] **Step 1: Write failing test** `HarmonySessionTest.kt` — assert that for a `SelectedDevice(platform=HARMONY, device=Connected(...))`, `createMaestro` builds a `Maestro` whose driver is a `HarmonyDriver`. (Inject a fake `HdcClient` factory or use MockK on the static device list.)
- [ ] **Step 2: Run, fail.**
- [ ] **Step 3: Implement** in `MaestroSessionManager.kt`:
  - In `selectDevice` (line 139): no special early-return needed; `PickDeviceInteractor.pickDevice` returns the Harmony `Device.Connected` and the existing `host == null` path (line 156-173) already returns `SelectedDevice(platform=device.platform, device=device, ...)`. Confirm the explicit-`--platform HarmonyOS` path with no host reaches this branch.
  - In `createMaestro` `when` (line 210), add:
```kotlin
                    Platform.HARMONY -> createHarmony(
                        selectedDevice.device.instanceId,
                        !connectToExistingSession,
                        driverHostPort,
                    )
```
  - Add the function (model on `createAndroid`, line 333):
```kotlin
    private fun createHarmony(
        instanceId: String,
        openDriver: Boolean,
        driverHostPort: Int?,
    ): Maestro {
        val driver = HarmonyDriver(
            hdc = HdcClient(serial = instanceId),
            hostPort = driverHostPort ?: 8012,
        )
        return Maestro.harmony(driver = driver, openDriver = openDriver)
    }
```
- [ ] **Step 4: Run, pass. Commit.**

### Task 4.3: CLI command branches

- [ ] **Step 1:** Add `Platform.HARMONY ->` to `StartDeviceCommand.kt:95` (`when(parsedPlatform)`) building a `DeviceSpec.Harmony` (mirror the Android arm, using `HarmonyLocale.fromString` and `os = deviceOs ?: osVersion?.let { "harmony-$it" } ?: default.os`).
- [ ] **Step 2:** Add `Platform.HARMONY -> DeviceSpec.Harmony.DEFAULT` to `PickDeviceView.kt:32`.
- [ ] **Step 3:** Add `is DeviceSpec.Harmony -> getOrCreateHarmonyDevice(...)` to `DeviceCreateUtil.kt:16`; implement a minimal `getOrCreateHarmonyDevice` returning a `Device.AvailableForLaunch` (or, if emulator creation is out of scope per P0, return the connected device / throw a clear "start the Harmony device manually" error).
- [ ] **Step 4:** Compile the CLI module: `./gradlew :maestro-cli:compileKotlin` — exhaustiveness errors here are the checklist for any missed branch. Fix until clean.
- [ ] **Step 5:** Run `./gradlew :maestro-cli:test`. Commit.

### Task 4.4: End-to-end print-hierarchy smoke

- [ ] **Step 1:** Build the CLI (`./gradlew :maestro-cli:installDist` or the project's run task — check CONTRIBUTING). With a real device connected, run `maestro --platform HarmonyOS print-hierarchy`. Expected: the live HarmonyOS view tree prints. Record output.

**DoD (P4):**
- `./gradlew :maestro-cli:compileKotlin :maestro-client:compileKotlin` clean (all `when(platform)` exhaustive).
- `maestro --platform HarmonyOS print-hierarchy` prints a real hierarchy on-device.
- Session test proves `HarmonyDriver` is instantiated for HARMONY.
- **Deliverable:** the platform is selectable end-to-end; P5/P6/P7 now implement behavior behind it.

---

# P5 — Write Path: Core Interactions

**Agent role:** Interaction. **Depends on:** P3, P4. **Blocks:** P8. **Parallel with:** P6, P7.

**Objective:** Implement the interaction methods so flows can act on the UI. Use the daemon socket leg if P0 documented it; otherwise the `uiInput` CLI leg (record which in the driver).

**Files:**
- Modify: `maestro-client/.../drivers/HarmonyDriver.kt`
- Create (if daemon used): `maestro-client/.../harmony/UiTestDaemonClient.kt` (socket JSON-RPC per P0)
- Create: `maestro-client/.../harmony/HarmonyKeyMap.kt`
- Test: `maestro-client/src/test/.../drivers/HarmonyDriverInteractionTest.kt`

**Method spec (each: TDD — fail, implement, pass, commit):**

| `Driver` method | Implementation (cite P0 syntax) | Test assertion (MockK on transport) |
|---|---|---|
| `tap(point)` | `uiInput click point.x point.y` (or daemon `Driver.click`) | emits click with coords |
| `longPress(point)` | `uiInput longClick x y` | emits longClick |
| `swipe(start,end,durationMs)` | `uiInput swipe x1 y1 x2 y2 <velocity>` — **P0 FACT: last arg is VELOCITY (px/s, 200–40000, default 600), NOT duration-ms.** Convert: `velocity = clamp(distance(start,end) / (durationMs/1000), 200, 40000)`. Put this in a shared `toVelocity()` helper, unit-test it (L1) | velocity computed from distance/duration, clamped to [200,40000] |
| `swipe(SwipeDirection,durationMs)` | use Android's EXACT ratios from `deviceInfo()` grid: UP center→(0.5w,0.1h); DOWN (0.5w,0.2h)→(0.5w,0.9h); RIGHT (0.1w,0.5h)→(0.9w,0.5h); LEFT (0.9w,0.5h)→(0.1w,0.5h) | each direction uses the SAME ratios as Android (identical scroll/swipe behavior) |
| `swipe(elementPoint,direction,durationMs)` | compute from element point + direction | correct vector |
| `scrollVertical()` | swipe from 80%→20% height | emits swipe |
| `inputText(text)` | `uiInput text <focusX> <focusY> "text"`; resolve focus via `findComponent(focused)`/from current hierarchy, else screen center | emits text |
| `eraseText(n)` | **delete N chars to match Android** — n× backspace (`uiInput keyEvent <Del>` per P0). Do NOT use `clearText` (clears all → misaligns) | emits exactly n key events |
| `pressKey(KeyCode)` | map via `HarmonyKeyMap` → `uiInput keyEvent <name>` | each KeyCode maps correctly |
| `backPress()` | `uiInput keyEvent Back` | emits Back |
| `isUnicodeInputSupported()` | `return false` — **match Android** (Android always returns false). Revisit only if L3 proves the uiInput UTF-8 path is safe | returns false |

### Task 5.1: HarmonyKeyMap

- [ ] Build `HarmonyKeyMap.kt` mapping Maestro `KeyCode` enum values to HarmonyOS key names/codes recorded in P0. Unit-test a representative set (BACK, ENTER, HOME, VOLUME_UP). Fail → implement → pass → commit.

### Task 5.2–5.x: implement each row above

- [ ] For each method: write a MockK test asserting the exact transport call, run-fail, implement, run-pass, commit. As each lands, **do not** add to `capabilities()` unless the capability is one Maestro gates on (interactions are not capability-gated; leave `capabilities()` as set in P3).

### Task 5.y: waitUntilScreenIsStatic + waitForAppToSettle

- [ ] Implement `waitUntilScreenIsStatic(timeoutMs)` by comparing two `screenCap()`/hierarchy snapshots separated by a short delay (mirror Android's intent; simplest: two `dumpLayout` hashes equal). Implement `waitForAppToSettle(initial, appId, timeoutMs)` to poll hierarchy stability and return the settled `ViewHierarchy`. Unit-test the stable/!stable branches with MockK. Commit.

### Task 5.z: L3 device-assertion tests (real device is available NOW — required, not optional)

- [ ] Create `HarmonyDriverDeviceTest.kt` tagged `@Tag("harmony-device")` (excluded from default CI, run via `./gradlew :maestro-client:test -Pharmony-device` or a tagged task). For each interaction, assert the EFFECT, not just the emitted command:
  - `tap` on a known element's bounds center → `contentDescriptor()` reflects the resulting state change (e.g. a toggled/selected node).
  - `inputText("maestro")` into a focused field → the field's `text` attribute in the next `dumpLayout` equals "maestro".
  - `eraseText(3)` → field text shortened by exactly 3 chars.
  - `swipe(UP)` on a scrollable → scroll position / visible nodes change.
  - `backPress` → hierarchy returns to the previous screen.
  - Each: run on device, assert read-back. This is the proof L2 cannot give.

**DoD (P5):**
- All interaction methods implemented with L1 (coord math / keymap) and L2 (command-contract) tests.
- **L3 device-assertion tests pass on the connected device** for tap/inputText/eraseText/swipe/backPress (execute-then-read-back).
- `eraseText` deletes N chars and `swipe(direction)` uses Android's exact ratios — verified by L3.
- `isKeyboardVisible()` implemented via the hierarchy IME-node heuristic (P0 signature); L3-tested by opening a field and asserting `true`, closing and asserting `false`. (This is REAL on Android — it must be implemented here, NOT deferred to P7.)
- **Deliverable:** UI actuation, proven on-device.

---

# P6 — App Lifecycle & System Sidecar

**Agent role:** AppLifecycle. **Depends on:** P4. **Blocks:** P8. **Parallel with:** P5, P7.

**Objective:** Implement app/state/media methods via `hdc shell aa/bm` (leg 3), using verbatim P0 syntax.

**Files:**
- Modify: `maestro-client/.../drivers/HarmonyDriver.kt`
- Create: `maestro-client/.../harmony/HarmonyAppManager.kt` (bundle/ability resolution helpers)
- Test: `maestro-client/src/test/.../drivers/HarmonyDriverLifecycleTest.kt`

**Method spec (each TDD):**

| `Driver` method | Implementation (P0 syntax) | Notes |
|---|---|---|
| `launchApp(appId, launchArguments)` | P0: parse `bm dump -n appId` for `"mainAbility"` (fully-qualified) + its `moduleName` (cache in `HarmonyAppManager`), then `aa start -b appId -a <ability> -m <module>`. launchArguments → `--ps <k> <v>` (String), `--pi <k> <v>` (Int), `--pb <k> <v>` (Boolean) per arg type | appId == bundleName; `acl` does NOT exist on device |
| `stopApp(appId)` | `aa force-stop appId` (P0-verified: "force stop process successfully.") | |
| `killApp(appId)` | `aa force-stop appId` (P0: no separate kill verb — same as stop) | |
| `clearAppState(appId)` | `bm clean -n appId -d` (data) `+ -c` (cache) — both P0-verified | |
| `openLink(link, appId, autoVerify, browser)` | `aa start -U <link>` (P0-verified) | |
| `setPermissions(appId, permissions)` | **P0: grant is a GAP** — `atm` has only `dump` (read: `atm dump -t -b appId`), no grant verb; `acl` absent. Runtime grant needs an on-device privileged API (`abilityAccessCtrl`). **Scope decision pending (see GAP escalation).** Until resolved: throw `UnsupportedOperationException` + record in matrix | grant = GAP at CLI level |
| `addMedia(mediaFiles)` | `hdc file send` each into the media dir + trigger media scan per P0 | |
| `hideKeyboard()` | `uiInput keyEvent Back` (or P0-confirmed hide) | reuses P5 transport |

### Tasks 6.1–6.x

- [ ] `HarmonyAppManager.kt`: `resolveMainAbility(bundle): String` parsing `bm dump`. Unit-test against a captured `bm dump` sample (record one in P0/here). Fail→impl→pass→commit.
- [ ] Each method row: MockK test on `HdcClient.shell(...)` arg → run-fail → implement → run-pass → commit.

### Task 6.y: L3 device-assertion tests (real device available NOW — required)

- [ ] Add cases to `HarmonyDriverDeviceTest.kt` (`@Tag("harmony-device")`) asserting EFFECTS on the connected device:
  - `launchApp(bundle)` → `contentDescriptor()` shows that app's UI; pass a launch argument and assert the app received it (if the test app echoes args).
  - `clearAppState(bundle)` → after relaunch, app is in first-run state (a known post-clear node visible).
  - `stopApp`/`killApp` → app no longer foreground.
  - `setPermissions(bundle, {"location":"allow"})` → permission is granted (read back via `bm dump`/perm query per P0).
  - `openLink(uri)` → expected handler app comes to foreground.
  - Run on device, assert read-back, commit.

**DoD (P6):**
- All lifecycle/state/media/permission methods implemented with L2 (command-contract) tests.
- **L3 device-assertion tests pass** for launchApp/clearAppState/stop/setPermissions/openLink (execute-then-read-back).
- `setPermissions` accepts the same semantic names as Android (camera/location/contacts/… + "all") — verified by an L3 grant-and-read-back.
- **Deliverable:** app lifecycle parity with Android, proven on-device.

---

# P7 — System Capabilities (align with Android's REAL implementations)

**Agent role:** SystemCaps. **Depends on:** P4 (+ P0 capability probe). **Blocks:** P8. **Parallel with:** P5, P6.

**Objective:** Every method here is **REAL on Android** (audited — see alignment baseline). Align by IMPLEMENTING each on HarmonyOS with the command P0 found. Throwing is permitted ONLY where P0 proved HarmonyOS has no platform mechanism, and each such case is recorded as an explicit alignment GAP. The only sanctioned no-ops are the two Android also no-ops: `clearKeychain` and `isUnicodeInputSupported`→`false`.

**SCOPE DECISION (user, 2026-05-29 — phase 1: ACCEPT THE GAPS).** P0 proved 6 capabilities have no HarmonyOS CLI mechanism: `setPermissions` (grant), `setOrientation`, `setLocation`, `setAirplaneMode`, `setProxy`, `startScreenRecording`. In phase 1 these **throw `UnsupportedOperationException` and are recorded as GAPs in the matrix** — the daemon (agent.so → `setOrientation`) and a privileged HAP agent (grant/location) are explicitly DEFERRED, not built now. So the ONLY rows actually IMPLEMENTED in P7 are: `isKeyboardVisible` (via `dumpLayout -i` IME-window detection — P0 signature `bundleName == "com.huawei.hmos.inputmethod"`), `clearKeychain` (no-op, matches Android), `isUnicodeInputSupported`→`false` (matches Android). The other 6 are GAP rows: implement as a throw + a test asserting the throw + a matrix entry.

**Files:**
- Modify: `maestro-client/.../drivers/HarmonyDriver.kt`
- Test: `maestro-client/src/test/.../drivers/HarmonyDriverSystemTest.kt` (L1/L2) + cases in `HarmonyDriverDeviceTest.kt` (L3)
- Create: `docs/superpowers/plans/harmony-capability-matrix.md`

**Method spec — Android baseline → HarmonyOS target (each TDD: L1/L2 + L3 device assertion):**

| `Driver` method | Android REAL behavior (the bar) | HarmonyOS target (per P0) | Degrade only if |
|---|---|---|---|
| `setOrientation(o)` | `settings put system user_rotation 0/1/2/3` | **P0: NO pure-CLI rotation verb.** Only via daemon `Driver.setDisplayRotation` (needs the daemon agent.so — see P2). Read-back for L3 via `hidumper -s DisplayManagerService` | GAP unless the daemon leg is built |
| `isKeyboardVisible()` | substring-match IME id in serialized hierarchy | same: detect IME node signature (P0) in dumpLayout tree | n/a — hierarchy-based, always doable |
| `setLocation(lat,lon)` | grant mock-loc perms + mock provider | P0 mock-location cmd | P0 proved no mock-location mechanism → throw + GAP |
| `setAirplaneMode(e)` / `isAirplaneModeEnabled()` | `cmd connectivity airplane-mode enable/disable` (+read) | P0 hdc cmd | P0 proved none → throw + GAP |
| `setProxy(h,p)` / `resetProxy()` | `settings put global http_proxy h:p` / `:0` | P0 hdc global-proxy cmd | P0 proved none → throw + GAP |
| `startScreenRecording(out)` | async `screenrecord` + pull on close | P0 record cmd → `ScreenRecording` that stops + `hdc file recv` | P0 proved none → throw + GAP |
| `clearKeychain()` | NOOP | NOOP (match) | — |
| `isUnicodeInputSupported()` | returns `false` | returns `false` (match) | — |

### Task 7.1–7.x: implement each REAL row (NOT degrade-first)

- [ ] For each implementable method, write **L1** (pure mapping, e.g. `DeviceOrientation`→rotation int) + **L2** (MockK: exact command emitted) + **L3 device assertion** (execute-then-read-back on the connected device), then run-fail → implement → run-pass → commit. L3 examples:
  - `setOrientation(LANDSCAPE_LEFT)` → assert `deviceInfo()` width/height swapped; reset after.
  - `setProxy("10.0.0.1", 8888)` → read the proxy setting back from device; `resetProxy()` → read cleared.
  - `setAirplaneMode(true)` → `isAirplaneModeEnabled() == true`; `setAirplaneMode(false)` → `false`.
  - `startScreenRecording(sink)` → record ~2s, close, assert the sink received a valid MP4.
  - `setLocation(...)` → if a read-back exists, assert; else assert no error and document the limited verification.
- [ ] `capabilities()`: add a `Capability` entry ONLY if Maestro gates the feature on one. The enum currently holds only `FAST_HIERARCHY` — verify no other gating exists; do NOT invent capabilities.

### Task 7.y: GAP handling + alignment matrix

- [ ] For any method P0 proved has no mechanism: `throw UnsupportedOperationException("HarmonyDriver: <method> not supported on HarmonyOS")` + a test asserting it throws. Add ONE consolidated test enumerating every gap method and asserting each throws (locks the "no silent no-op" contract).
- [ ] Create `harmony-capability-matrix.md`: one row per Driver method = {Android: REAL/NOOP, HarmonyOS: IMPLEMENTED / MATCHED-NOOP / GAP, evidence = L3 test name or P0 gap reason}. **This document IS the answer to "is the capability range aligned with Android."**

**DoD (P7):**
- Every system method is IMPLEMENTED with a passing L3 device-assertion test, OR (gap only) throws a clear, tested exception justified by a recorded P0 finding.
- `capabilities()` accurate; no invented capabilities.
- `harmony-capability-matrix.md` enumerates ALL Driver methods with Android-vs-HarmonyOS status + evidence; every gap is explicit and justified.
- No silent no-op except `clearKeychain` / `isUnicodeInputSupported` (both match Android).
- **Deliverable:** verified, Android-aligned system surface + the alignment matrix.

---

# P8 — MCP, E2E, and Documentation

**Agent role:** Integration. **Depends on:** P4 (+ ideally P5–P7 merged). **Blocks:** release.

**Objective:** Wire the MCP server branches, add an e2e flow, and document HarmonyOS support.

**Files:**
- Modify: `maestro-cli/.../mcp/McpMaestroSessionManager.kt:73` (+ add `createHarmonySession`)
- Modify: `maestro-cli/.../mcp/viewer/McpViewerServer.kt:71` (StreamDeviceType.forConnected + enum variant)
- Modify: `maestro-cli/.../mcp/tools/ViewHierarchyFormatters.kt:214` (add `"harmony"` schema)
- Modify: `maestro-orchestra/.../validation/AppValidator.kt:75` (add `Platform.HARMONY` arm — no-op validation like Android, or min-OS check if P0 gives version data)
- Modify: `e2e/run_tests` (add a `harmony` branch mirroring `android`); Create: `e2e/workspaces/harmony/` flow set
- Modify: `README.md` (platform list), `CONTRIBUTING.md` if build steps change

### Task 8.1: MCP branches

- [ ] Add `Platform.HARMONY -> createHarmonySession(device, streamDeviceType)` to `McpMaestroSessionManager.kt:73` and implement `createHarmonySession` modeled on `createAndroidSession` (line 80): build `McpViewerDriver(HarmonyDriver(HdcClient(device.instanceId), 8012), "harmony")`, `Maestro.harmony(driver)`, `platform = "harmony"`.
- [ ] Add a `HARMONY` variant to `StreamDeviceType` and a `device.platform == HARMONY -> HARMONY` arm in `forConnected` (McpViewerServer.kt:71).
- [ ] Add `"harmony" -> createAndroidSchema()` (reuse Android's, since the parser normalizes to Android-style attributes) to `ViewHierarchyFormatters.kt:214`.
- [ ] Compile `:maestro-cli` — fix any remaining exhaustiveness errors. Commit.

### Task 8.2: AppValidator

- [ ] Add `Platform.HARMONY ->` arm to `AppValidator.kt:75` (no-op or min-OS per P0). Run `./gradlew :maestro-orchestra:test`. Commit.

### Task 8.3: L4 e2e alignment suite (the strongest alignment proof)

- [ ] Add a `harmony` branch to `e2e/run_tests` mirroring the `android` path (filter by platform, run `maestro --platform HarmonyOS test` on each flow).
- [ ] Run the SAME flow contracts the Android e2e covers against a HarmonyOS target app: if `e2e/demo_app` has a HarmonyOS build, reuse `e2e/demo_app/.maestro/` directly (note: demo_app is Flutter — confirm whether a HarmonyOS Flutter build exists; if not, create `e2e/workspaces/harmony/` with an equivalent flow set covering launchApp/tapOn/inputText/eraseText/swipe/scroll/assertVisible/assertNotVisible/clearState/openLink, and document the substitution).
- [ ] The bar: every `passing/` flow that passes on Android also passes on HarmonyOS; every `failing/` flow still fails. Record a flow-by-flow Android-vs-HarmonyOS pass/fail table into `harmony-capability-matrix.md`.
- [ ] Wire into CI only if a HarmonyOS runner exists; otherwise mark the suite manual and `log` the CI exclusion explicitly (no silent coverage gap).

### Task 8.4: Docs

- [ ] Update `README.md` platform coverage to include HarmonyOS. Add a short `docs/harmonyos.md`: prerequisites (`hdc`, device in dev mode), supported/unsupported capabilities (link the P7 matrix), and `maestro --platform HarmonyOS test flow.yaml` usage.

### Task 8.5: Full build + test gate

- [ ] Run the full build/test: `./gradlew build` (or the project's verification task). Expected: green. Commit.

**DoD (P8):**
- MCP server supports HarmonyOS devices; full project `./gradlew build` is green.
- **L4 e2e alignment suite runs on-device**: the Android-equivalent `passing/` flows pass on HarmonyOS, `failing/` still fail; the flow-by-flow alignment table is recorded.
- README/docs reflect HarmonyOS support and link the capability matrix.
- **Deliverable:** shippable, Android-aligned HarmonyOS platform support, proven flow-for-flow against the Android e2e contract.

---

## Cross-cutting acceptance (whole project DoD)

- [ ] `maestro --platform HarmonyOS print-hierarchy` shows a live tree (P4).
- [ ] **Verification layering honored:** every capability has L1 (if pure) or L3 device-assertion coverage — not L2-only. L3 tests pass on the connected device (P3/P5/P6/P7).
- [ ] **L4 alignment proven:** the Android e2e `passing/` flow contract passes on HarmonyOS flow-for-flow; `failing/` still fail (P8).
- [ ] Every `Driver` method is implemented to match Android's REAL behavior, OR throws a tested `UnsupportedOperationException` justified by a P0 gap finding. The only no-ops are `clearKeychain` and `isUnicodeInputSupported`→`false` (both match Android) (P7).
- [ ] `harmony-capability-matrix.md` exists: one row per Driver method, Android-vs-HarmonyOS status + evidence (L3 test name or gap reason) — the explicit answer to "is the range aligned with Android" (P7/P8).
- [ ] `./gradlew build` green; new pure-logic & command-contract code unit-tested with JUnit5 + Truth + MockK (all phases).

## Spec coverage self-check

- Platform enum/model → P1. Driver contract (all 38 methods) → P2 skeleton + P3 (read) + P5 (interaction) + P6 (lifecycle) + P7 (system); each method appears in exactly one implementing phase's spec table. CLI/session/device-listing → P4. MCP/validation/e2e/docs → P8. Locale → P1. Device protocol facts → P0 (referenced by P2/P3/P5/P6/P7). No `Driver` method is left unassigned.
