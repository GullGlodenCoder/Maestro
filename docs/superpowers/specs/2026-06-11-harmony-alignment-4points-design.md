# HarmonyOS Alignment — Four Remaining Gaps (Design)

Date: 2026-06-11
Status: Approved
Device used for verification: HarmonyOS real device `56T0225315000402` (uitest 6.0.2.3)

## Background

After P0–P9 (see `docs/superpowers/plans/harmony-capability-matrix.md`), HarmonyOS support
stands at 28 implemented / 4 matched-noop / 8 gaps of 40 `Driver` methods. Four
non-Driver-method alignment items remain open:

1. No CI job for HarmonyOS e2e (`e2e/run_tests` has a `harmony` branch but nothing invokes it).
2. `maestro record` / `maestro cloud` unverified on HarmonyOS. `record` depends on
   `Driver.startScreenRecording` (RecordCommand.kt:153) — currently a GAP.
3. `HarmonyDriverDeviceTest` is opt-in (`-PincludeHarmonyDevice`), hardcodes serial
   `56T0225315000402`, and retains fixed `Thread.sleep` calls → flaky and machine-bound.
4. uitest `agent.so` deployment is a manual convention (license blocks vendoring it in the
   Apache-2.0 tree), so `setOrientation` is "conditional" on every new device.

## Verified facts the design relies on

- The uitest daemon supports a screen-capture stream: a **second** TCP connection to port
  8012, envelope `{"module":"com.ohos.devicetest.hypiumApiHelper","method":"Captures",
  "params":{"api":"startCaptureScreen","args":[]},"request_id":...}`, one text ack line
  (contains `true`), then a raw JPEG stream delimited by SOI/EOI markers (`FFD8`/`FFD9`).
  Stop via `stopCaptureScreen` on the same connection. (Verified from hmdriver2 1.4.4
  `_screenrecord.py`.)
- PyPI wheel `hmdriver2-1.4.4-py3-none-any.whl` ships `hmdriver2/assets/uitest_agent_v1.0.7.so`
  and `uitest_agent_v1.1.0.so` (149686 bytes — byte-size-identical to the agent currently on
  the dev device). PyPI JSON API is reachable from this network; GitHub API is not.
- `org.jcodec:jcodec` is already a `maestro-client` dependency (build.gradle.kts:159) —
  incremental JPEG→mp4 encoding needs no new dependency.
- The existing `DaemonConnection` seam in `UiTestDaemonClient` is line-oriented
  (PrintWriter/BufferedReader) — unsuitable for the binary capture stream; the recorder
  needs its own raw-stream connection type.
- With the compatible agent deployed, `uitest start-daemon singleness` opens port 8012 on
  the dev device (re-verified 2026-06-11).

## Workstream A — `maestro harmony setup-agent` CLI subcommand (gap 4)

New picocli command group `maestro harmony`, first subcommand `setup-agent`:

1. Resolve target device (`--device` flag, else the single connected device; error if 0 or >1).
2. Query `https://pypi.org/pypi/hmdriver2/json` for the latest wheel URL; download to a temp dir.
3. Extract the highest-versioned `hmdriver2/assets/uitest_agent_v*.so` from the wheel (a zip).
4. Explicit consent: print the source URL plus a notice that the binary derives from the
   HarmonyOS SDK and is distributed via hmdriver2 (MIT packaging); interactive confirm,
   `--yes` to skip (CI).
5. Idempotency: compare size/sha256 against `/data/local/tmp/agent.so` on device; skip the
   push when identical.
6. `hdc file send` + `chmod 755`, kill any stale uitest daemon, then reuse
   `UiTestDaemonClient.ensureStarted()` to start and verify port 8012.
7. Update `UiTestDaemonClient`'s agent-absent `IllegalStateException` message to point at
   `maestro harmony setup-agent`.

Maestro's tree contains only download logic, never the binary — the fetch is user-initiated
on the user's machine, keeping the Apache-2.0 tree clean. npm (`soul-maestro`) users get the
command too, unlike a repo-only script.

Tests: L1 version-selection logic over asset names; L2 command contract with mocked
downloader + `HdcClient`; L3 idempotent re-run on the real device.

## Workstream B — `startScreenRecording` via daemon JPEG stream (gap 2)

New `maestro.harmony.UiTestCaptureClient` (separate from the line-protocol client):

- Opens its own TCP connection through the same 8012 forward; sends the `Captures`
  envelope, reads the one-line ack, then switches to raw-stream mode.
- A background thread splits frames on JPEG SOI/EOI markers (handling markers that straddle
  chunk boundaries) and feeds each frame straight into a jcodec `AWTSequenceEncoder`
  (10 fps, temp mp4 file) — incremental encoding, constant memory.
- `ScreenRecording.close()`: send `stopCaptureScreen`, finish the encoder, copy the mp4
  into the `out: Sink`.
- `HarmonyDriver.startScreenRecording`: lazily start the daemon (same path as
  `setOrientation`); agent-absent error points at `setup-agent`.
- Capability matrix: 8 GAPs → 7. `maestro record` unlocked on HarmonyOS; docs recommend
  `--local` rendering (the default `RemoteVideoRenderer` uploads to mobile.dev).
- `maestro cloud`: documented as unsupported (mobile.dev SaaS has no HarmonyOS device pool).
  No code change.

Tests: L1 JPEG frame splitter (incl. cross-chunk case); L2 envelope contract (fake
connection); L3 real-device 3-second recording asserting mp4 magic bytes + decodable frame
count > 0; one manual `maestro --platform HarmonyOS record --local` run.

## Workstream C — de-flake `HarmonyDriverDeviceTest` + first-class gradle task (gap 3)

- Serial resolution: `MAESTRO_HARMONY_SERIAL` env var → else first device from
  `hdc list targets`; **skip (JUnit assumption), not fail**, when no device is connected.
- Replace remaining fixed `Thread.sleep` calls with a generic `pollUntil(condition)` helper
  (covers negative conditions: "SearchField gone", "keyboard visible", …).
- New `:maestro-client:harmonyDeviceTest` Test task that includes only the `harmony-device`
  tag — replaces the obscure `-PincludeHarmonyDevice` switch for direct runs. The default
  `test` task's exclusion stays unchanged.

## Workstream D — e2e orchestration script + docs (gap 1)

- New `e2e/run_harmony_e2e.sh`: check hdc + device → build or reuse the CLI
  (`MAESTRO_BIN` injectable) → `./run_tests harmony` → optional `--device-tests` to also
  run `harmonyDeviceTest` → print artifact paths, propagate exit code. Any future CI
  (GitLab manual job, GHA self-hosted) simply calls this script.
- `docs/harmonyos.md`: new "e2e & CI" section (real-device-only constraint, script usage,
  self-hosted runner note); record/cloud support status; `setup-agent` usage; refreshed
  capability matrix link.

Decision context: GitHub-hosted runners cannot attach an hdc device, and the internal
GitLab runner is not registered yet — so the deliverable is the reusable script + docs,
not a CI YAML.

## Order & verification

A → B (B's L3 needs the agent A deploys) → C → D. One commit (or small series) per
workstream. Final verification on device `56T0225315000402`:

1. `maestro harmony setup-agent` idempotent re-run.
2. `maestro --platform HarmonyOS record --local` produces a playable mp4.
3. `./gradlew :maestro-client:harmonyDeviceTest` all green.
4. `e2e/run_harmony_e2e.sh` end-to-end green.
5. Repo-wide compile + default `test` stays green (no harmony-device leakage).
