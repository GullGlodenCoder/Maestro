# HarmonyOS uitest daemon — setOrientation PoC facts (Phase P9)

**Recon date:** 2026-05-29
**Device:** serial `56T0225315000402` (HUAWEI HarmonyOS, foldable), `uitest --version` = `6.0.2.3`
**Scope:** GATE verification that `Driver.setDisplayRotation` over the uitest daemon (TCP 8012)
measurably rotates the display on a REAL device, before any driver code is written.

---

## GATE VERDICT: **PASS**

`uitest` daemon on TCP 8012 came up, `Driver.create` handshake succeeded, and
`Driver.setDisplayRotation(1)` **measurably rotated the display**:

| measurement            | before (ROTATION_0) | after `setDisplayRotation(1)` (ROTATION_90) |
|------------------------|---------------------|---------------------------------------------|
| `Driver.getDisplayRotation` | `0`            | `1`                                          |
| `Driver.getDisplaySize`     | `{x:1320, y:2120}` | `{x:2120, y:1320}` (W/H **swapped**)     |
| `hidumper DisplayManagerService` | `Width:1320 Height:2120` | `Width:2120 Height:1320`     |

All three independent signals agree → rotation is real, not just an API echo.

### CRITICAL GOTCHA (must be in production code)
`setDisplayRotation` rotates the **display**, but a foreground window that is hard-locked to
portrait (e.g. the **launcher / Home screen**) snaps it straight back — the call returns
`{"result":null}` (success, no exception) yet `getDisplaySize` still reports portrait.

Rotation only takes visible effect when the foreground app supports landscape. In this PoC the
rotation was a no-op while the launcher was foreground, and **succeeded** once a rotatable app
(system Gallery, `com.huawei.hmos.photos`) was brought to the foreground.

Implication for Maestro `setOrientation`: it will rotate the display, but whether the
foreground app actually re-lays-out depends on that app honoring the orientation (same caveat as
Android `setOrientation` for portrait-locked activities). Call
`Driver.setDisplayRotationEnabled(true)` first (disables the auto-rotation lock) — it does not hurt,
though in this PoC the launcher still overrode it; the deciding factor was the foreground app.

---

## Task A — Agent source + LICENSE verdict

The daemon's TCP 8012 listener is opened by a native `agent.so` that
`uitest start-daemon` dlopen's from `/data/local/tmp/agent.so`. Sources investigated, in
preference order:

1. **Official HarmonyOS / DevEco SDK — NO redistributable daemon agent.**
   Searched `/Applications/DevEco-Studio.app/Contents/sdk/`. Found only:
   - `@ohos.UiTest.d.ts` (API *declarations*, ets + js) — documents the enum and methods (see Task C).
   - `@ohos/hypium` (a TypeScript/ets *build-time* test framework under `ets-loader/node_modules`) —
     NOT a runtime daemon agent, no `.so`.
   No `agent.so` / `uitest_agent_*.so` ships anywhere in the SDK. There is **no documented official
   way to bootstrap TCP 8012** from a plain CLI on this device — bare `uitest start-daemon` /
   `uitest start-daemon singleness` start a process but rely on the dlopen'd `agent.so`.

2. **hmdriver2's agent.so — USABLE, MIT-licensed.**
   `git clone https://github.com/codematrixer/hmdriver2`. LICENSE = **MIT** ("Copyright (c) 2024 matrixer").
   Bundled binaries under `hmdriver2/assets/`:
   - `uitest_agent_v1.1.0.so` — 149686 bytes, md5 `24c91422ff166c44201295a7b42b97b2`  ← used in PoC
   - `uitest_agent_v1.0.7.so` — 149685 bytes, md5 `2552270faf0f47fe4201095127626b84`

3. **Approach chosen for the PoC + licensing caveat for shipping in Maestro (Apache-2.0):**
   - PoC used hmdriver2's `uitest_agent_v1.1.0.so` (MIT) pushed to `/data/local/tmp/agent.so`.
   - **Licensing caveat:** hmdriver2's *Python source* is MIT (Apache-2.0-compatible), but the
     `.so` itself is a **prebuilt binary almost certainly derived from the HarmonyOS uitest SDK**
     (it implements Huawei's `callHypiumApi` protocol). MIT covers the hmdriver2 repo's own code; it
     does NOT clearly grant redistribution rights over a HarmonyOS-SDK-derived binary. **Do NOT
     vendor this `.so` into the Apache-2.0 Maestro tree** without legal sign-off.
   - **Recommended for production:** do NOT bundle the binary. Either (a) require the user's DevEco
     SDK / device to already provide a working agent and fetch/verify it at runtime, or (b) fetch
     hmdriver2's agent on demand (download + md5-pin) at first use, documented separately — same
     pattern hmdriver2 uses. Treat the agent as an external, user-provided/downloaded asset.
   - **Note on this device:** `/data/local/tmp/agent.so` already had a *different* agent present
     (600245 bytes, md5 `f68387643d7b1430ad1fd7fff03b3b8f`) — larger than hmdriver2's and likely
     pushed by DevEco/IDE tooling. That one, when its daemon was running, **reset the TCP connection**
     on the first request (version/protocol mismatch with the plain `singleness` daemon). The PoC
     only worked after replacing it with hmdriver2's `v1.1.0` agent and restarting the daemon.
     The original was restored afterward.

---

## Task B — Bring the daemon up (exact commands)

```bash
SERIAL=56T0225315000402

# 1. (one-time) push the agent the singleness daemon expects, then chmod
hdc -t $SERIAL shell "rm -f /data/local/tmp/agent.so"          # remove stale/locked agent first
hdc -t $SERIAL file send uitest_agent_v1.1.0.so /data/local/tmp/agent.so
hdc -t $SERIAL shell "chmod +x /data/local/tmp/agent.so"
hdc -t $SERIAL shell "md5sum /data/local/tmp/agent.so"          # expect 24c91422ff166c44201295a7b42b97b2

# 2. kill any existing singleness daemon (so it re-dlopens the new agent), then start fresh
hdc -t $SERIAL shell "kill -9 <pid>"                            # for each `uitest start-daemon singleness` pid
hdc -t $SERIAL shell "uitest start-daemon singleness" &         # backgrounded; opens TCP 8012 via agent.so

# 3. forward the port and verify it is listening
hdc -t $SERIAL fport tcp:8012 tcp:8012                          # -> Forwardport result:OK
python3 -c "import socket;s=socket.socket();s.settimeout(3);s.connect(('127.0.0.1',8012));print('OK')"
```

Verified: after this, `socket.connect(('127.0.0.1',8012))` succeeds (the device has no `netstat`/`awk`
and `/proc/net/tcp` was not readable, so the python connect is the definitive listening check).

**Gotchas during bring-up:**
- `hdc file send` to `/data/local/tmp/agent.so` failed with `operation not permitted` while the old
  file existed/was in use → `rm -f` it first, then send.
- The plain singleness daemon's process is owned by `shell` but `pkill -f` returned
  `Permission denied`; `kill -9 <pid>` worked.
- A pre-existing daemon started with a *different* agent.so resets the connection on first request
  (`ConnectionResetError`). With the correct agent it instead returns valid JSON.

---

## Task C — Protocol, end-to-end (verbatim transcript)

**Transport:** TCP `127.0.0.1:8012` (via `hdc fport`). **Requests** are newline-terminated JSON,
one object per line. Request envelope = `module` `com.ohos.devicetest.hypiumApiHelper`, `method` `callHypiumApi`,
`params` = `{api, this, args, message_type:"hypium"}`, plus `request_id`. **Responses** are a single
JSON object `{"result": ...}` (or `{"exception": ...}` on error) with **NO trailing newline**
(re-verified on-device 2026-06-11; read raw bytes until the buffer parses as JSON — `readLine()` hangs).
Encoding matters: send compact JSON (`separators=(',',':')`, `ensure_ascii=False`) — same as hmdriver2.

Verbatim request/response (newlines added between pairs for readability):

```
REQ:  {"module":"com.ohos.devicetest.hypiumApiHelper","method":"callHypiumApi","params":{"api":"Driver.create","this":null,"args":[],"message_type":"hypium"},"request_id":"20260529155923379"}
RESP: {"result":"Driver#0"}

REQ:  {"module":"com.ohos.devicetest.hypiumApiHelper","method":"callHypiumApi","params":{"api":"Driver.getDisplayRotation","this":"Driver#0","args":[],"message_type":"hypium"},"request_id":"20260529155923389"}
RESP: {"result":1}            # (was 0 before rotation; shown here after a prior setRotation(1))

REQ:  {"module":"com.ohos.devicetest.hypiumApiHelper","method":"callHypiumApi","params":{"api":"Driver.getDisplaySize","this":"Driver#0","args":[],"message_type":"hypium"},"request_id":"20260529155923395"}
RESP: {"result":{"displayId":0,"x":2120,"y":1320}}

REQ:  {"module":"com.ohos.devicetest.hypiumApiHelper","method":"callHypiumApi","params":{"api":"Driver.setDisplayRotationEnabled","this":"Driver#0","args":[true],"message_type":"hypium"},"request_id":"20260529155923401"}
RESP: {"result":null}

REQ:  {"module":"com.ohos.devicetest.hypiumApiHelper","method":"callHypiumApi","params":{"api":"Driver.setDisplayRotation","this":"Driver#0","args":[1],"message_type":"hypium"},"request_id":"20260529155923407"}
RESP: {"result":null}
```

**The load-bearing `setDisplayRotation` request/response (ROTATION_90):**
```
REQ:  {"module":"com.ohos.devicetest.hypiumApiHelper","method":"callHypiumApi","params":{"api":"Driver.setDisplayRotation","this":"Driver#0","args":[1],"message_type":"hypium"},"request_id":"<ts>"}
RESP: {"result":null}
```
…then `getDisplaySize` returned `{"result":{"displayId":0,"x":2120,"y":1320}}` (W/H swapped vs the
`{x:1320,y:2120}` baseline) → rotation confirmed.

**Restore to ROTATION_0 (verified):**
```
REQ:  ...{"api":"Driver.setDisplayRotation","this":"Driver#0","args":[0],...}
RESP: {"result":null}
# getDisplayRotation -> 0 ; getDisplaySize -> {"displayId":0,"x":1320,"y":2120}
```

### Handshake / session quirks
- First call MUST be `Driver.create` with `this:null`, `args:[]` → returns handle string `"Driver#0"`.
- Pass that handle as `this` on every subsequent call.
- Reads: a single `recv` may not contain the whole line; accumulate until the buffer parses as JSON
  (or until a `\n`). Connection stays open for the whole session; closed at the end.

---

## DisplayRotation ↔ DeviceOrientation mapping

From `@ohos.UiTest.d.ts` (DevEco SDK, `declare enum DisplayRotation`):

| arkXTest `DisplayRotation` | int value (the `args[0]` to send) | meaning                       | Maestro DeviceOrientation |
|----------------------------|-----------------------------------|-------------------------------|---------------------------|
| `ROTATION_0`               | `0`                               | vertical / portrait            | PORTRAIT (default)        |
| `ROTATION_90`              | `1`                               | 90° clockwise → horizontal     | LANDSCAPE_LEFT            |
| `ROTATION_180`             | `2`                               | 180° → upside-down portrait    | UPSIDE_DOWN               |
| `ROTATION_270`             | `3`                               | 270° clockwise → horizontal    | LANDSCAPE_RIGHT           |

`setDisplayRotation` arg and `getDisplayRotation` result are these plain ints (0..3). The L/R landscape
naming should be validated against Maestro's existing orientation semantics when wiring the driver.

---

## Read-only rotation observability (no daemon needed)
`hdc -t <serial> shell "hidumper -s DisplayManagerService -a '-a'"` reports current state in lines:
- `Rotation:  <0..3>`  and  `Width: <w>` / `Height: <h>`  and  `Bounds<L,T,W,H>: 0, 0, <w>, <h>,`
- Baseline here: `Rotation: 0`, `Width: 1320 Height: 2120`.
- NOTE: the `DMS KEY EVENTS LIST` lines (`screenId: 0 rotation: N width: ...`) are **historical**
  boot/fold events with timestamps — do NOT parse those as current state; use the `Rotation:` /
  `Width:` / `Height:` summary lines.

---

## Task D — Cleanup performed (device restored)
- `setDisplayRotation(0)` → rotation back to `0`, size back to `1320×2120`. **Confirmed.**
- Daemon killed (`kill -9` the `uitest start-daemon singleness` pid) — no `start-daemon` procs remain. **Confirmed.**
- Original on-device `agent.so` restored from backup (md5 `f68387643d7b1430ad1fd7fff03b3b8f`,
  600245 bytes); temporary backup `agent.so.p9bak` removed. **Confirmed.**
- Port forward removed (`hdc fport rm tcp:8012 tcp:8012`); no 8012 forward present. **Confirmed.**

---

## Summary for P9 driver work
- `setOrientation` IS implementable on HarmonyOS via the uitest daemon
  (`Driver.setDisplayRotation`, arg 0..3). **No pure-CLI path exists** (`uitest uiInput` has no rotate verb).
- The daemon path requires a working native `agent.so` at `/data/local/tmp/agent.so` + a restarted
  `uitest start-daemon singleness`. **Licensing: do not vendor a HarmonyOS-SDK-derived `.so` into the
  Apache-2.0 tree** — fetch/verify it at runtime or require it from the user's environment.
- Production code should: push/verify agent → kill+restart singleness daemon → fport 8012 →
  `Driver.create` → `Driver.setDisplayRotationEnabled(true)` → `Driver.setDisplayRotation(<0..3>)`.
- Expect rotation to be a no-op against portrait-locked foreground windows (e.g. launcher) — same
  class of limitation as Android per-activity orientation locks.
