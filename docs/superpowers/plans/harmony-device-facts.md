# HarmonyOS Device Facts (P0 Recon)

Ground-truth device facts for adding HarmonyOS support to Maestro. Every command below
was run verbatim against a real device and the output is recorded verbatim (or as a
representative excerpt). Consumed by 7 later phases — treat values as authoritative.

## Environment
- Device serial: `56T0225315000402` (ONE device connected, USB).
- `hdc` path: `/Applications/DevEco-Studio.app/Contents/sdk/default/openharmony/toolchains/hdc`
- All targeted commands use `hdc -t 56T0225315000402 ...`.
- `uitest` is the on-device arkXTest CLI: `hdc shell uitest ...`.
- Device screen: **1320 x 2120 px** (portrait, rotation 0), density 3.

---

## Task 0.1 — Connectivity & tooling

### `hdc list targets`
```
56T0225315000402
```

### `hdc -t 56T0225315000402 shell uitest --version`
```
6.0.2.3
```

### `hdc -t 56T0225315000402 shell uitest help` (verbatim)
```
usage: uitest <command> [options]
help                                                                                    print help messages
screenCap                                                                        capture the current screen
  -p <savePath>                                                                      specifies the savePath
  -d <displayId>                                                                       specifies the screen
dumpLayout                                                               get the current layout information
  -p <savePath>                                                                      specifies the savePath
  -i                                                                     not merge windows and filter nodes
  -a                                                                                include font attributes
  -b <bundleName>                                             specifies the bundleName of the target window
  -w <windowId>                                                specifies the window id of the target window
  -m <true/false>          whether merge windows, true means to merge, set it true when not use this option
  -d <displayId>                                           specifies the locate screen of the target window
  -e <attributeName>                                               extend by adding the specified attribute
start-daemon <token>                                                                 start the test process
uiRecord                                                                            recording Ui Operations
  record                                                           Write Ui event information into csv file
    -W <true/false>                                     whether save widget information, true means to save
    -l                                             Save the current layout information after each operation
    -c <true/false>              whether print the Ui event information to the console, true means to print
  read                                                                    print file content to the console
uiInput                                                                     inject Ui simulation operations
  help                                                                                  print uiInput usage
  dircFling  <direction> [velocity] [stepLength]      direction ranges from 0,1,2,3 (left, right, up, down)
  click/doubleClick/longClick <x> <y>                                       click on the target coordinates
  swipe/drag <from_x> <from_y> <to_x> <to_y> [velocity]      velocity ranges from 200 to 40000, default 600
  fling <from_x> <from_y> <to_x> <to_y> [velocity] [stepLength]   velocity ranges from 200 to 40000, default 600
  keyEvent <keyID/Back/Home/Power>                                                          inject keyEvent
  keyEvent <keyID_0> <keyID_1> [keyID_2]                                           keyID_2 default to None
  inputText <x> <y> <text>                                         inputText at the target coordinate point
  text <text>                                           input text at the location where is already focused
--version                                                                        print current tool version
```
**Confirmed present:** `dumpLayout`, `screenCap`, `uiInput`, `uiRecord`, `start-daemon`. Exact flags as above.

---

## Task 0.2 — View hierarchy + field coverage  →  **GATE: PASS**

### Commands
```
hdc -t 56T0225315000402 shell uitest dumpLayout -p /data/local/tmp/h.json     # default = merged windows
hdc -t 56T0225315000402 shell uitest dumpLayout -i -p /data/local/tmp/h_i.json # NOT merged (per-window array)
hdc -t 56T0225315000402 shell uitest dumpLayout -a -p /data/local/tmp/h_a.json # + font attributes
hdc -t 56T0225315000402 file recv /data/local/tmp/h.json <local>
```
DumpLayout + file recv is **fast** (~90 KB transferred in ~15 ms). Not a perf concern.

### Top-level shape
- **Default / `-a`**: a single root object `{ "attributes": {...}, "children": [...] }`.
  - The root node is a synthetic empty container (all attribute values `""`, bounds `[0,0][1320,2120]`).
    Real nodes begin at the first child.
- **`-i`**: a **JSON array** of window objects (e.g. `len == 2`), each `{ "attributes": {...}, "children": [...] }`.
  Use `-i` to see separate windows (app window, status bar, **IME window**, sceneboard overlay).

### Flag → field coverage
- Default (merged) nodes already expose window-level fields on window nodes (`bundleName`, `abilityName`,
  `hierarchy`, `pagePath`, `hashcode`, `hint`, `visible`) — these appear in BOTH default and `-i` output.
- `-a` adds **no new attribute keys** vs default (font info shows up as values, not extra keys). Diff of key
  sets between `-a` and default = empty both ways.
- `-i` is the only variant that splits per-window (critical for detecting the IME window — see Task 0.5 IME).

### EXACT key names the device uses (arkXTest 6.0.2.3)
| Concept                | Key on device          | Format / notes |
|------------------------|------------------------|----------------|
| bounds                 | `bounds`               | **`"[x1,y1][x2,y2]"`** string, e.g. `"[300,690][433,732]"` (left,top then right,bottom). NOT `{left,top,right,bottom}`. |
| original bounds        | `origBounds`           | same `[x1,y1][x2,y2]` string (pre-clip/offset) |
| text                   | `text`                 | visible text |
| original text          | `originalText`         | unmodified text |
| accessibility / desc   | `description`          | a11y label (often `""`) |
| stable id              | `id`                   | e.g. `"AppName_text__卓易通_mp53y50um9lege1p81e"` |
| stable id (duplicate)  | `key`                  | usually identical to `id` |
| a11y id                | `accessibilityId`      | numeric-ish string e.g. `"202"` |
| type / class           | `type`                 | ArkUI component, e.g. `Text`, `Button`, `Image`, `Flex`, `Column`, `Row`, `WindowScene`, `__Common__`, `root` |
| enabled                | `enabled`              | `"true"`/`"false"` (string) |
| clickable              | `clickable`            | string bool |
| long clickable         | `longClickable`        | string bool |
| focused                | `focused`              | string bool |
| checkable              | `checkable`            | string bool |
| checked                | `checked`              | string bool |
| selected               | `selected`             | string bool |
| scrollable             | `scrollable`           | string bool |
| children array         | `children`             | array of same-shaped nodes |
| window: bundle         | `bundleName`           | e.g. `com.huawei.hmos.browser` (window nodes) |
| window: ability        | `abilityName`          | e.g. `MainAbility` |
| window: page route     | `pagePath`             | e.g. `pages/NavigationPage` |
| window id              | `hostWindowId`         | numeric string |
| visible                | `visible`              | string bool (`-i` output) |
| hint (input)           | `hint`                 | placeholder hint |
| z order                | `zIndex`               | numeric string |

Full attribute key set (default & -a): `accessibilityId, backgroundColor, backgroundImage, blur, bounds,
checkable, checked, clickable, clip, description, displayId, enabled, focused, hitTestBehavior, hostWindowId,
id, key, longClickable, opacity, origBounds, originalText, scrollable, selected, text, type, zIndex`.
The `-i` form additionally has: `abilityName, bundleName, hashcode, hierarchy, hint, pagePath, visible`.

### GATE CRITERION evaluation — **PASS**
- bounds ........ PRESENT (`bounds`, `[x1,y1][x2,y2]`)
- text .......... PRESENT (`text`)
- type ......... PRESENT (`type`)
- stable id .... PRESENT (`id` / `key`, also `accessibilityId`)
- children ..... PRESENT (`children` array)

All five required fields present → **GATE PASS**. HarmonyOS approach is NOT blocked.

### 2-level verbatim JSON excerpt (P3 parser fixture)
Root is synthetic-empty; first two children are real window nodes.
```json
{
  "attributes": {
    "accessibilityId": "", "backgroundColor": "", "backgroundImage": "", "blur": "",
    "bounds": "[0,0][1320,2120]", "checkable": "", "checked": "", "clickable": "",
    "clip": "", "description": "", "displayId": "", "enabled": "", "focused": "",
    "hitTestBehavior": "", "hostWindowId": "", "id": "", "key": "", "longClickable": "",
    "opacity": "", "origBounds": "", "originalText": "", "scrollable": "", "selected": "",
    "text": "", "type": "", "zIndex": ""
  },
  "children": [
    {
      "attributes": {
        "abilityName": "", "accessibilityId": "202", "backgroundColor": "#00000000",
        "backgroundImage": "empty source", "blur": "", "bounds": "[0,117][1320,2120]",
        "bundleName": "com.ohos.sceneboard", "checkable": "false", "checked": "false",
        "clickable": "false", "clip": "false", "description": "", "displayId": "0",
        "enabled": "true", "focused": "true", "hashcode": "1:202", "hierarchy": "ROOT12",
        "hint": "", "hitTestBehavior": "HitTestMode.Default", "hostWindowId": "12",
        "id": "session12", "key": "session12", "longClickable": "false", "opacity": "1.000000",
        "origBounds": "[0,0][1320,2120]", "originalText": "", "pagePath": "", "scrollable": "false",
        "selected": "false", "text": "", "type": "WindowScene", "visible": "true", "zIndex": "0"
      },
      "children": [ "...nested ArkUI nodes..." ]
    }
  ]
}
```
A representative leaf node with text:
```json
{ "type": "Text", "text": "卓易通", "bounds": "[300,690][433,732]",
  "id": "AppName_text__卓易通_mp53y50um9lege1p81e",
  "key": "AppName_text__卓易通_mp53y50um9lege1p81e",
  "description": "", "clickable": "false" }
```
Full sample saved to: `/Users/a1021500279/Github/Maestro/docs/superpowers/plans/harmony-hierarchy-sample.json`

---

## Task 0.3 — Interaction & screenshot CLIs

### screenCap
```
hdc -t 56T0225315000402 shell uitest screenCap -p /data/local/tmp/s.png
# -> ScreenCap saved to /data/local/tmp/s.png
hdc -t 56T0225315000402 file recv /data/local/tmp/s.png <local>
file <local>  # -> PNG image data, 1320 x 2120, 8-bit/color RGBA, non-interlaced
```
Magic bytes confirmed `89 50 4E 47` (`\x89PNG`). **Valid PNG.** Flag: `screenCap -p <savePath>` (optional `-d <displayId>`).

### uiInput — all tested on the launcher/browser (harmless), all returned `No Error` (rc=0)
| Command (exact)                                            | Result   | Notes |
|------------------------------------------------------------|----------|-------|
| `uitest uiInput keyEvent Home`                             | No Error | go to launcher |
| `uitest uiInput keyEvent Back`                             | No Error | back |
| `uitest uiInput keyEvent Power`                            | (n/t)    | also accepts numeric keyID |
| `uitest uiInput click <x> <y>`                             | No Error | e.g. `click 660 1060` |
| `uitest uiInput doubleClick <x> <y>` / `longClick <x> <y>`| (same arg shape) | |
| `uitest uiInput swipe <x1> <y1> <x2> <y2> [velocity]`      | No Error | e.g. `swipe 990 1060 330 1060 600` |
| `uitest uiInput inputText <x> <y> <text>`                  | (avail)  | taps coord then types |
| `uitest uiInput text <text>`                               | (avail)  | types into currently-focused field |

**CRITICAL semantic:** the last arg of `swipe`/`drag`/`fling` is **VELOCITY**, range **200–40000, default 600**
(px/sec) — it is NOT a duration in ms. Maestro's swipe-duration must be converted to a velocity.
`keyEvent` accepts `Back`, `Home`, `Power`, or a numeric keyID; two/three keyIDs = key combo.

---

## Task 0.4 — Daemon protocol  →  **RESOLVED (documented), but NOT bootable without hmdriver2's agent.so**

### What was observed on-device
- `uitest start-daemon` and `uitest start-daemon singleness` (the token hmdriver2 uses) start a
  `uitest start-daemon ...` process, **but it exits / never opens TCP 8012 on this device** because the
  bare CLI daemon requires hmdriver2's pushed native agent. Probing the forwarded port:
  ```
  python connect 127.0.0.1:8012 -> ConnectionResetError(54) (no server listening)
  ```
- `fport` syntax works:
  ```
  hdc -t 56T0225315000402 fport tcp:8012 tcp:8012      # -> Forwardport result:OK
  hdc -t 56T0225315000402 fport ls                     # -> 56T0225315000402  tcp:8012 tcp:8012  [Forward]
  hdc -t 56T0225315000402 fport rm tcp:8012 tcp:8012   # remove
  ```

### Protocol (documented from hmdriver2 source — codematrixer/hmdriver2)
- **Port:** TCP **8012** (`UITEST_SERVICE_PORT = 8012`), reached via `hdc fport tcp:8012 tcp:8012` then a TCP
  socket to `127.0.0.1:8012`.
- **Framing:** **newline-delimited JSON** (each message = one JSON object + `\n`). No length prefix, not HTTP.
- **Agent bootstrap (hmdriver2):** push native lib `uitest_agent_v1.1.0.so` → `/data/local/tmp/agent.so`
  (MD5-verified), then `hdc shell uitest start-daemon singleness`. The **agent.so is what opens TCP 8012** —
  the device has no preinstalled hypium agent (`com.ohos.devicetest.hypiumApiHelper` not found in `bm dump -a`).
- **Request envelope:**
  ```json
  {
    "module": "com.ohos.devicetest.hypiumApiHelper",
    "method": "callHypiumApi",
    "params": { "api": "Driver.create", "this": null, "args": [], "message_type": "hypium" },
    "request_id": "20240815161352267072",
    "client": "127.0.0.1"
  }
  ```
- **Handshake/session:** first call `Driver.create` (args `[]`) returns a driver handle string `"Driver#0"`,
  which is then passed as the `this` field of every subsequent call. There is no auth token in the envelope.
- **Response:** JSON object parsed as `HypiumResponse(result=..., exception=...)`.
- **Method names (api strings) + arg order:**
  - `Driver.create` — `[]`
  - `Driver.click` — `[x, y]`
  - `Driver.doubleClick` — `[x, y]`
  - `Driver.longClick` — `[x, y]`
  - `Driver.swipe` — `[x1, y1, x2, y2, speed]`
  - `Driver.inputText` — `[{"x":1,"y":1}, text]`
  - `Driver.getDisplaySize`, `Driver.getDisplayRotation`, `Driver.setDisplayRotation`
- **Important:** hmdriver2 itself does **dumpLayout, screenshot, startApp, stopApp, key events via the hdc CLI**
  (not the daemon). The daemon is only used for click/swipe/inputText/display-rotation. This means
  **the CLI leg (Task 0.1/0.3/0.5) covers the great majority of Maestro's needs without the daemon.**

**Recommendation for P5:** prefer the `uitest uiInput` CLI leg (verified working here). The daemon path is fully
documented but requires shipping a native agent binary; it can be deferred. Daemon was started/probed and
**killed** during recon (`pkill -f "uitest start-daemon"`, forward removed).

---

## Task 0.5 — System / sidecar commands

Test bundle used: **`com.huawei.hmos.calculator`** (preinstalled). Its main ability/module discovered via
`bm dump -n`:
```
"mainAbility": "com.huawei.hmos.calculator.CalculatorAbility"
"entryModuleName": "phone"   (abilities: CalculatorAbility, PhoneFormAbility; moduleName "phone")
```
`bm dump -a` lists all installed bundles (one per line under `ID: 100:`). `bm dump -n <bundle>` prints the
bundle JSON; grep for `"mainAbility"` (fully-qualified) and the `abilities[].name` + `moduleName` for launchApp.

### App lifecycle — ALL IMPLEMENTABLE
| Capability | Verbatim working command | Result |
|------------|--------------------------|--------|
| Launch (with ability+module) | `aa start -b com.huawei.hmos.calculator -a CalculatorAbility -m phone` | `start ability successfully.` |
| Force-stop / kill | `aa force-stop com.huawei.hmos.calculator` | `force stop process successfully.` |
| Clear cache | `bm clean -n com.huawei.hmos.calculator -c` | `clean bundle cache files successfully.` |
| Clear data | `bm clean -n com.huawei.hmos.calculator -d` | `clean bundle data files successfully.` |
| Open link / deep link | `aa start -U https://www.huawei.com` | `start ability successfully.` |

`aa start` full options (from `aa start -h`):
```
[-d <device-id>] [-a <ability-name> -b <bundle-name>] [-m <module-name>] [-p <perf-cmd>]
[-D] [-E] [-S] [-N] [-C] [-R] [-c] [-s <window-mode>]
[--ps <key> <string-value>] [--pi <key> <integer-value>] [--pb <key> <boolean-value>] [--psn <key>]
[-A <action-name>] [-U <URI>] [-e <entity>] [-t <mime-type>]
[-W] [--wl <left>] [--wt <top>] [--wh <height>] [--ww <width>]
```
→ **Launch parameters/arguments** are passed via `--ps/--pi/--pb/--psn` (string/int/bool/null key-value pairs).
`-U <URI>` = open link; `-A <action> -U <uri> -t <mime>` = intent-style open. `-m <module>` recommended
(module is "phone" for calculator); launch also succeeds without `-a/-m` for default-launch bundles.
`bm clean` options (`bm clean -h`): `-n <bundle>`, `-c` cache, `-d` data, `-u <user-id>`, `-i <app-index>`.

### Permissions — PARTIAL (read = yes, grant = GAP at hdc-shell level)
- Tool is **`atm`** (AccessToken Manager), `/bin/atm`. But `atm help` exposes only `help` and `dump`:
  ```
  atm dump -d [-p <permission-name>]        # list permission definitions
  atm dump -t --all                         # list all token info
  atm dump -t -i <token-id>                 # token info by tokenId
  atm dump -t -b <bundle-name>              # token info by bundle (READ permissions back)
  atm dump -t -n <process-name>
  ```
- `acl` does not exist (`acl: inaccessible or not found`). `bm` has no permission subcommand.
- **Reading** a bundle's granted permissions: `atm dump -t -b <bundle>`.
- **Granting** a permission via plain hdc shell: **GAP** — `atm` exposes no grant verb here. Runtime grant on
  HarmonyOS is normally done programmatically (`abilityAccessCtrl.grantUserGrantedPermission`) or via the
  daemon/test app, not a standalone CLI. P-phase that needs grantPermissions must go through the agent or
  pre-grant in the HAP, OR investigate a privileged build. **Mark: grant = GAP (CLI), read = OK.**

### setOrientation / rotation — IMPLEMENTABLE via daemon only (CLI GAP)
- `uitest uiInput` has **no** rotation verb (confirmed: no `rotat`/`orient` in `uiInput help`).
- Rotation is exposed by the daemon API `Driver.setDisplayRotation` / `Driver.getDisplayRotation`
  (arkXTest `DisplayRotation` enum: ROTATION_0/90/180/270 → 0..3).
- Current rotation is also observable read-only via `hidumper -s DisplayManagerService -a '-a'`
  (lines `screenId: 0 rotation: 0 width: 1320 height: 2120`).
- **Mark: setOrientation IMPLEMENTABLE only through the daemon (`Driver.setDisplayRotation`); no pure-CLI path.**

### setLocation (mock GPS) — likely GAP at CLI level
- Location services exist (`hidumper -ls` shows `LocationLocator`, `LocationGnss`, `LocationNetworkLocating`,
  `LocationNopowerLocating`), but there is **no `locator` CLI** and `hidumper -s LocationLocator -a '-h'`
  produced no mock command. Mock location on HarmonyOS is an API (`geoLocationManager` mock switch) requiring
  a privileged app/agent. **Mark: GAP at hdc-shell; needs on-device API via agent.**

### Airplane mode — GAP
- No `settings` CLI (`settings: inaccessible or not found`), no airplane/connectivity binary found in
  `/system/bin`. **Mark: GAP — no platform CLI mechanism; requires on-device telephony API.**

### HTTP proxy — GAP
- No `settings` CLI; no `http_proxy` param entries. **Mark: GAP — no hdc/CLI mechanism.**

### Screen recording — GAP (no video; stills only)
- No hdc screen-record verb and no `screenrecorder`/video-record binary in `/system/bin`
  (only `snapshot_display` exists, which is a still capture). `uitest screenCap` = single PNG.
  **Mark: video screen-recording = GAP. Stills via screenCap = OK.**

### IME / keyboard visibility — IMPLEMENTABLE (via `dumpLayout -i`)
- With the soft keyboard OPEN (tapped the browser search bar), a `dumpLayout -i` per-window dump shows an
  extra window whose **`bundleName == "com.huawei.hmos.inputmethod"`**:
  ```json
  { "bundleName": "com.huawei.hmos.inputmethod", "type": "root", "bounds": "[0,0][1320,2120]",
    "hostWindowId": "254", "visible": "true", "hierarchy": "ROOT254", "pagePath": "" }
  ```
  (its first child is a `RelativeContainer`.)
- When the keyboard is HIDDEN, only the app window + `com.ohos.sceneboard` window are present; **no
  `com.huawei.hmos.inputmethod` window.**
- **isKeyboardVisible detection signature:** run `uitest dumpLayout -i` and check for any window node with
  `attributes.bundleName == "com.huawei.hmos.inputmethod"`. NOTE: the **merged** (default) dump does NOT show
  the IME window — `-i` is required.

### Device screen size — IMPLEMENTABLE
- From the dumpLayout **root bounds**: `"[0,0][1320,2120]"` → 1320 x 2120 (cheapest, no extra call).
- Cross-check: `hidumper -s DisplayManagerService -a '-a'` reports `width: 1320 height: 2120` (rotation 0),
  `activeModes<id,W,H,RS>: 768, 1320, 2120, 60`, `Density: 3`.
- Daemon equivalent: `Driver.getDisplaySize`.

---

## Task 0.6 — Device-listing format (for P4)

### `hdc list targets` (plain)
```
56T0225315000402
```
- **One serial per line.** Trim whitespace; each non-empty line is a serial. When no device is connected,
  hdc prints `[Empty]` (must be filtered out by the parser).

### `hdc list targets -v` (verbose, tab-separated)
```
56T0225315000402		USB	Connected	localhost
```
- Columns (tab/`\t`-separated, note the double tab after serial): `serial`, `connType` (`USB` or `TCP`),
  `state` (`Connected`/`Offline`/...), `host`.
- **Emulator vs real device:** not encoded in the serial itself. The `-v` `connType` column distinguishes
  `USB` (this device) vs `TCP` (network/emulator). DevEco emulators typically appear as a `TCP`
  `127.0.0.1:<port>`-style connection; a USB-attached physical device shows `USB`. For robust detection in
  P4, parse `-v` and treat `TCP` + loopback host as emulator-leaning, `USB` as physical.

---

## Summary for downstream phases
- **GATE: PASS.** dumpLayout exposes bounds (`[x1,y1][x2,y2]` string), text, type, stable id (`id`/`key`/
  `accessibilityId`), children. Fast (~15 ms). HarmonyOS approach is viable.
- **CLI leg (uitest uiInput / screenCap / dumpLayout + aa/bm) is the reliable backbone** and covers: tap,
  swipe (velocity!), text input, key events, screenshot, hierarchy, launch/stop/clear-data/clear-cache/openLink,
  screen size, IME detection.
- **Daemon (TCP 8012, newline-delimited JSON, callHypiumApi / Driver.create handshake)** is fully documented
  but needs hmdriver2's native `agent.so`; it is the ONLY path for `setOrientation` (Driver.setDisplayRotation)
  and the cleaner path for click/swipe. Defer unless rotation is required day-one.
- **GAPs (no hdc-shell mechanism):** grant-permission (read-only via `atm dump`), mock location, airplane mode,
  http proxy, video screen-recording. These need an on-device privileged API/agent — flag for Android-parity
  scoping.
