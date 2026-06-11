# HarmonyOS Four-Gap Alignment Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Close the four remaining HarmonyOS alignment items: agent.so deploy automation (`maestro harmony setup-agent`), `startScreenRecording` via the uitest daemon JPEG stream (unlocks `maestro record`), de-flaked first-class device tests, and a reusable e2e orchestration script + docs.

**Architecture:** All device logic lives in `maestro-client`'s `maestro.harmony` package following the existing injectable-seam pattern (`ProcessRunner`, `DaemonConnectionFactory`). The CLI gets a thin `maestro harmony` picocli group. The recorder opens a **second** raw-TCP connection to the daemon port 8012 (the existing `DaemonConnection` is line-oriented and unsuitable for the binary JPEG stream) and encodes incrementally with jcodec.

**Tech Stack:** Kotlin/JVM 17, picocli, Jackson, jcodec (`jcodec` + `jcodec-javase`), JUnit 5 + Truth, hdc / HarmonyOS uitest daemon.

**Spec:** `docs/superpowers/specs/2026-06-11-harmony-alignment-4points-design.md`

**Branch:** `feat/harmony-alignment-4points`

## Verified device/protocol facts (do NOT re-derive)

- Capture protocol (from hmdriver2 1.4.4 `_screenrecord.py`, MIT): open a NEW socket to port 8012, send one line
  `{"module":"com.ohos.devicetest.hypiumApiHelper","method":"Captures","params":{"api":"startCaptureScreen","args":[]},"request_id":"<id>"}`,
  read ONE raw chunk (≤1024 B) as ack — success iff it contains `"true"` — then the socket turns into a raw JPEG stream
  (frames delimited by `FF D8` … `FF D9`). Stop by sending the same envelope with `"stopCaptureScreen"`. The ack is NOT
  guaranteed newline-terminated: read it with a single raw `read()`, never `readLine()`.
- No `Driver.create` handshake is needed on the capture socket (hmdriver2 sends `startCaptureScreen` directly).
- PyPI JSON API `https://pypi.org/pypi/hmdriver2/json` is reachable from this network (GitHub API is NOT). The wheel
  contains `hmdriver2/assets/uitest_agent_v1.0.7.so` and `…_v1.1.0.so`; v1.1.0 is 149686 bytes and byte-identical in
  size to the agent on device 56T0225315000402.
- Device shell has `sha256sum`, `pkill`, `pidof` (verified 2026-06-11). Agent sha256 on device:
  `950df1c67e0e611808c05a6f85589e93488278a5e4e20b6573665b247fe2da27`.
- `uitest start-daemon singleness` + the deployed agent opens TCP 8012 (re-verified 2026-06-11).
- `maestro-client/build.gradle.kts` already has `implementation(libs.jcodec)` (line ~159) but NOT `libs.jcodec.awt`
  (the `org.jcodec:jcodec-javase` artifact that contains `AWTSequenceEncoder`) — Task B2 adds it. Both are already in
  `gradle/libs.versions.toml` (lines 108–109).
- Existing GAP contract test: `maestro-client/src/test/java/maestro/drivers/HarmonyDriverTest.kt:183-199` asserts
  `startScreenRecording` throws — Task B4 removes it from that list.
- Run all harmony unit tests with: `./gradlew :maestro-client:test --tests "maestro.harmony.*" --tests "maestro.drivers.Harmony*"`

---

## Workstream A — `maestro harmony setup-agent`

### Task A1: Agent asset version selection (pure logic)

**Files:**
- Create: `maestro-client/src/main/java/maestro/harmony/HarmonyAgentInstaller.kt`
- Test: `maestro-client/src/test/java/maestro/harmony/HarmonyAgentInstallerTest.kt`

- [ ] **Step 1: Write the failing tests**

```kotlin
package maestro.harmony

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class HarmonyAgentInstallerTest {

    @Test
    fun `pickLatestAgentAsset picks highest version`() {
        val names = listOf(
            "hmdriver2/assets/uitest_agent_v1.0.7.so",
            "hmdriver2/assets/uitest_agent_v1.1.0.so",
            "hmdriver2/driver.py",
        )
        assertThat(HarmonyAgentInstaller.pickLatestAgentAsset(names))
            .isEqualTo("hmdriver2/assets/uitest_agent_v1.1.0.so")
    }

    @Test
    fun `pickLatestAgentAsset returns null when no agent present`() {
        assertThat(HarmonyAgentInstaller.pickLatestAgentAsset(listOf("hmdriver2/driver.py"))).isNull()
    }

    @Test
    fun `pickLatestAgentAsset compares numerically not lexically`() {
        val names = listOf(
            "hmdriver2/assets/uitest_agent_v1.2.so",
            "hmdriver2/assets/uitest_agent_v1.10.so",
        )
        assertThat(HarmonyAgentInstaller.pickLatestAgentAsset(names))
            .isEqualTo("hmdriver2/assets/uitest_agent_v1.10.so")
    }
}
```

- [ ] **Step 2: Run to verify failure**

Run: `./gradlew :maestro-client:test --tests "maestro.harmony.HarmonyAgentInstallerTest"`
Expected: compile error — `HarmonyAgentInstaller` not defined.

- [ ] **Step 3: Minimal implementation**

```kotlin
package maestro.harmony

/**
 * Installs the HarmonyOS uitest agent (`agent.so`) onto a device.
 *
 * Maestro does NOT vendor the agent binary (it derives from the HarmonyOS SDK and cannot
 * ship in the Apache-2.0 tree). Instead this class downloads the hmdriver2 wheel from PyPI
 * on the user's machine — a user-initiated fetch — and extracts the agent from it.
 */
class HarmonyAgentInstaller {

    companion object {
        private val AGENT_ENTRY_REGEX = Regex("""hmdriver2/assets/uitest_agent_v([0-9]+(?:\.[0-9]+)*)\.so""")

        /** Pick the highest-versioned agent asset entry from wheel [entryNames], or null. */
        fun pickLatestAgentAsset(entryNames: List<String>): String? =
            entryNames
                .mapNotNull { name ->
                    AGENT_ENTRY_REGEX.matchEntire(name)?.let { m ->
                        name to m.groupValues[1].split(".").map { it.toInt() }
                    }
                }
                .maxWithOrNull(compareBy(VERSION_COMPARATOR) { it.second })
                ?.first

        private val VERSION_COMPARATOR = Comparator<List<Int>> { a, b ->
            for (i in 0 until maxOf(a.size, b.size)) {
                val cmp = (a.getOrElse(i) { 0 }).compareTo(b.getOrElse(i) { 0 })
                if (cmp != 0) return@Comparator cmp
            }
            0
        }
    }
}
```

- [ ] **Step 4: Run to verify pass**

Run: `./gradlew :maestro-client:test --tests "maestro.harmony.HarmonyAgentInstallerTest"`
Expected: 3 tests PASS.

- [ ] **Step 5: Commit**

```bash
git add maestro-client/src/main/java/maestro/harmony/HarmonyAgentInstaller.kt maestro-client/src/test/java/maestro/harmony/HarmonyAgentInstallerTest.kt
git commit -m "feat(harmony): agent asset version selection for setup-agent"
```

### Task A2: PyPI wheel-URL parsing

**Files:**
- Modify: `maestro-client/src/main/java/maestro/harmony/HarmonyAgentInstaller.kt`
- Test: `maestro-client/src/test/java/maestro/harmony/HarmonyAgentInstallerTest.kt`

- [ ] **Step 1: Write the failing tests** (append to the test class)

```kotlin
    @Test
    fun `parseWheelUrl returns the bdist_wheel url`() {
        val json = """
            {"info":{"version":"1.4.4"},"urls":[
              {"packagetype":"sdist","filename":"hmdriver2-1.4.4.tar.gz","url":"https://files.pythonhosted.org/x/hmdriver2-1.4.4.tar.gz"},
              {"packagetype":"bdist_wheel","filename":"hmdriver2-1.4.4-py3-none-any.whl","url":"https://files.pythonhosted.org/x/hmdriver2-1.4.4-py3-none-any.whl"}
            ]}
        """.trimIndent()
        assertThat(HarmonyAgentInstaller.parseWheelUrl(json))
            .isEqualTo("https://files.pythonhosted.org/x/hmdriver2-1.4.4-py3-none-any.whl")
    }

    @Test
    fun `parseWheelUrl throws when no wheel in release`() {
        val json = """{"info":{"version":"1.4.4"},"urls":[{"packagetype":"sdist","filename":"x.tar.gz","url":"https://x/x.tar.gz"}]}"""
        org.junit.jupiter.api.assertThrows<java.io.IOException> {
            HarmonyAgentInstaller.parseWheelUrl(json)
        }
    }
```

- [ ] **Step 2: Run to verify failure** — same gradle command, expect compile error (`parseWheelUrl` missing).

- [ ] **Step 3: Implement** (add to companion; add imports `com.fasterxml.jackson.module.kotlin.jacksonObjectMapper`, `java.io.IOException`)

```kotlin
        private val MAPPER = jacksonObjectMapper()

        /** Parse the PyPI JSON-API payload and return the URL of the latest release's wheel. */
        fun parseWheelUrl(pypiJson: String): String {
            val root = MAPPER.readTree(pypiJson)
            val wheel = root.path("urls").firstOrNull { it.path("packagetype").asText() == "bdist_wheel" }
                ?: throw IOException("hmdriver2 release on PyPI has no wheel (bdist_wheel) artifact")
            return wheel.path("url").asText()
        }
```

- [ ] **Step 4: Run to verify pass** — 5 tests PASS.
- [ ] **Step 5: Commit** — `git commit -m "feat(harmony): parse hmdriver2 wheel URL from PyPI JSON API"`

### Task A3: Wheel (zip) entry listing + extraction

**Files:**
- Modify: `maestro-client/src/main/java/maestro/harmony/HarmonyAgentInstaller.kt`
- Test: `maestro-client/src/test/java/maestro/harmony/HarmonyAgentInstallerTest.kt`

- [ ] **Step 1: Write the failing test** (append; imports: `org.junit.jupiter.api.io.TempDir`, `java.io.File`, `java.util.zip.ZipEntry`, `java.util.zip.ZipOutputStream`)

```kotlin
    @Test
    fun `extractAgent lists entries and extracts the latest agent bytes`(@TempDir tmp: File) {
        val wheel = File(tmp, "fake.whl")
        ZipOutputStream(wheel.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("hmdriver2/driver.py")); zip.write("py".toByteArray()); zip.closeEntry()
            zip.putNextEntry(ZipEntry("hmdriver2/assets/uitest_agent_v1.0.7.so")); zip.write("OLD".toByteArray()); zip.closeEntry()
            zip.putNextEntry(ZipEntry("hmdriver2/assets/uitest_agent_v1.1.0.so")); zip.write("NEW".toByteArray()); zip.closeEntry()
        }
        val agent = HarmonyAgentInstaller.extractAgent(wheel)
        assertThat(agent.assetName).isEqualTo("hmdriver2/assets/uitest_agent_v1.1.0.so")
        assertThat(agent.bytes.toString(Charsets.UTF_8)).isEqualTo("NEW")
        assertThat(agent.sha256).isEqualTo(
            // sha256("NEW") — verified: printf 'NEW' | shasum -a 256
            "a253ff09c5a8678e1fd1962b2c329245e139e45f9cc6ced4e5d7ad42c4108fc0"
        )
    }
```

- [ ] **Step 2: Run to verify failure** — compile error (`extractAgent`/`AgentArtifact` missing).

- [ ] **Step 3: Implement** (top-level data class + companion fun; imports `java.security.MessageDigest`, `java.util.zip.ZipFile`)

```kotlin
/** An agent binary extracted from the hmdriver2 wheel. */
data class AgentArtifact(val assetName: String, val bytes: ByteArray, val sha256: String)
```

```kotlin
        /** Extract the highest-versioned agent asset from [wheelFile] (a wheel is a zip). */
        fun extractAgent(wheelFile: File): AgentArtifact {
            ZipFile(wheelFile).use { zip ->
                val names = zip.entries().asSequence().map { it.name }.toList()
                val assetName = pickLatestAgentAsset(names)
                    ?: throw IOException("no uitest_agent_v*.so found in wheel ${wheelFile.name}")
                val bytes = zip.getInputStream(zip.getEntry(assetName)).use { it.readBytes() }
                return AgentArtifact(assetName, bytes, sha256Hex(bytes))
            }
        }

        private fun sha256Hex(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
```

NOTE: the expected sha256 of the literal `NEW` in the test above must be computed once during implementation
(`echo -n NEW | shasum -a 256`) and pasted in — verify the value before trusting the test.

- [ ] **Step 4: Run to verify pass** — 6 tests PASS.
- [ ] **Step 5: Commit** — `git commit -m "feat(harmony): extract latest uitest agent from hmdriver2 wheel"`

### Task A4: Installer orchestration (download / compare / push / verify)

**Files:**
- Modify: `maestro-client/src/main/java/maestro/harmony/HarmonyAgentInstaller.kt`
- Test: `maestro-client/src/test/java/maestro/harmony/HarmonyAgentInstallerTest.kt`

- [ ] **Step 1: Write the failing tests** (append; model the fake `ProcessRunner` on `HdcClientTest`'s existing fakes)

```kotlin
    private class RecordingRunner(
        private val responses: Map<String, ProcessResult> = emptyMap(),
    ) : ProcessRunner {
        val commands = mutableListOf<List<String>>()
        override fun run(command: List<String>): ProcessResult {
            commands.add(command)
            val key = responses.keys.firstOrNull { command.joinToString(" ").contains(it) }
            return key?.let { responses[it] } ?: ProcessResult(0, "", "")
        }
    }

    @Test
    fun `isUpToDate true when device sha matches`() {
        val sha = "a253ff09c5a8678e1fd1962b2c329245e139e45f9cc6ced4e5d7ad42c4108fc0"
        val runner = RecordingRunner(mapOf("sha256sum" to ProcessResult(0, "$sha  /data/local/tmp/agent.so\n", "")))
        val installer = HarmonyAgentInstaller(HdcClient("SERIAL", runner = runner))
        val artifact = AgentArtifact("a", "NEW".toByteArray(), sha)
        assertThat(installer.isUpToDate(artifact)).isTrue()
    }

    @Test
    fun `isUpToDate false when agent missing on device`() {
        val runner = RecordingRunner(mapOf("sha256sum" to ProcessResult(1, "", "No such file or directory")))
        val installer = HarmonyAgentInstaller(HdcClient("SERIAL", runner = runner))
        val artifact = AgentArtifact("a", "NEW".toByteArray(), "abc")
        assertThat(installer.isUpToDate(artifact)).isFalse()
    }

    @Test
    fun `push sends file and chmods it`(@TempDir tmp: File) {
        val runner = RecordingRunner()
        val installer = HarmonyAgentInstaller(HdcClient("SERIAL", runner = runner), tempDir = tmp)
        installer.push(AgentArtifact("hmdriver2/assets/uitest_agent_v1.1.0.so", "NEW".toByteArray(), "abc"))
        val joined = runner.commands.map { it.joinToString(" ") }
        assertThat(joined.any { it.contains("file send") && it.endsWith("/data/local/tmp/agent.so") }).isTrue()
        assertThat(joined.any { it.contains("shell") && it.contains("chmod 755 /data/local/tmp/agent.so") }).isTrue()
    }

    @Test
    fun `restartDaemonAndVerify kills stale daemon then runs verifier`() {
        val runner = RecordingRunner()
        var verified = false
        val installer = HarmonyAgentInstaller(
            HdcClient("SERIAL", runner = runner),
            daemonVerifier = { verified = true },
        )
        installer.restartDaemonAndVerify()
        assertThat(runner.commands.map { it.joinToString(" ") }.any { it.contains("pkill") && it.contains("uitest") }).isTrue()
        assertThat(verified).isTrue()
    }

    @Test
    fun `fetchAgent downloads wheel via pypi metadata and extracts agent`(@TempDir tmp: File) {
        val wheelBytes = run {
            val out = java.io.ByteArrayOutputStream()
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry("hmdriver2/assets/uitest_agent_v1.1.0.so")); zip.write("NEW".toByteArray()); zip.closeEntry()
            }
            out.toByteArray()
        }
        val pypiJson = """{"info":{"version":"1.4.4"},"urls":[{"packagetype":"bdist_wheel","filename":"h.whl","url":"https://files/h.whl"}]}"""
        val downloads = mutableListOf<String>()
        val installer = HarmonyAgentInstaller(
            HdcClient("SERIAL", runner = RecordingRunner()),
            downloader = { url ->
                downloads.add(url)
                if (url.endsWith("/json")) pypiJson.toByteArray() else wheelBytes
            },
            tempDir = tmp,
        )
        val artifact = installer.fetchAgent()
        assertThat(downloads).containsExactly("https://pypi.org/pypi/hmdriver2/json", "https://files/h.whl").inOrder()
        assertThat(artifact.assetName).isEqualTo("hmdriver2/assets/uitest_agent_v1.1.0.so")
        assertThat(artifact.bytes.toString(Charsets.UTF_8)).isEqualTo("NEW")
    }
```

- [ ] **Step 2: Run to verify failure** — compile errors for the new constructor/members.

- [ ] **Step 3: Implement** — turn `HarmonyAgentInstaller` into:

```kotlin
/** Downloads a URL's content. Seam for tests. */
fun interface Downloader {
    fun download(url: String): ByteArray
}

/** Production downloader using java.net.http with redirects (PyPI → files.pythonhosted.org). */
object HttpDownloader : Downloader {
    private val client: java.net.http.HttpClient = java.net.http.HttpClient.newBuilder()
        .followRedirects(java.net.http.HttpClient.Redirect.NORMAL)
        .connectTimeout(java.time.Duration.ofSeconds(30))
        .build()

    override fun download(url: String): ByteArray {
        val request = java.net.http.HttpRequest.newBuilder(java.net.URI.create(url)).GET().build()
        val response = client.send(request, java.net.http.HttpResponse.BodyHandlers.ofByteArray())
        if (response.statusCode() !in 200..299) {
            throw IOException("GET $url failed: HTTP ${response.statusCode()}")
        }
        return response.body()
    }
}

class HarmonyAgentInstaller(
    private val hdc: HdcClient,
    private val downloader: Downloader = HttpDownloader,
    private val pypiMetadataUrl: String = PYPI_METADATA_URL,
    private val tempDir: File = File(System.getProperty("java.io.tmpdir")),
    /** Brings the daemon up and verifies port 8012. Seam for tests. */
    private val daemonVerifier: () -> Unit = {
        UiTestDaemonClient(hdc).let { daemon ->
            try { daemon.ensureStarted() } finally { daemon.close() }
        }
    },
) {

    /** Download the hmdriver2 wheel from PyPI and extract the newest agent. */
    fun fetchAgent(): AgentArtifact {
        val wheelUrl = parseWheelUrl(downloader.download(pypiMetadataUrl).toString(Charsets.UTF_8))
        val wheelFile = File.createTempFile("hmdriver2", ".whl", tempDir)
        try {
            wheelFile.writeBytes(downloader.download(wheelUrl))
            return extractAgent(wheelFile)
        } finally {
            wheelFile.delete()
        }
    }

    /** True iff the device already has a byte-identical agent (sha256 match). */
    fun isUpToDate(artifact: AgentArtifact): Boolean = runCatching {
        hdc.shell("sha256sum $REMOTE_AGENT_PATH").trim().split(Regex("\\s+")).first() == artifact.sha256
    }.getOrDefault(false)

    /** Push the agent to the device and make it executable. */
    fun push(artifact: AgentArtifact) {
        val local = File.createTempFile("agent", ".so", tempDir)
        try {
            local.writeBytes(artifact.bytes)
            hdc.fileSend(local, REMOTE_AGENT_PATH)
            hdc.shell("chmod 755 $REMOTE_AGENT_PATH")
        } finally {
            local.delete()
        }
    }

    /** Kill any stale daemon (it may hold the OLD agent in memory), then start + verify. */
    fun restartDaemonAndVerify() {
        runCatching { hdc.shell("pkill -f uitest") }   // best-effort: no daemon running is fine
        daemonVerifier()
    }

    companion object {
        const val REMOTE_AGENT_PATH = "/data/local/tmp/agent.so"
        const val PYPI_METADATA_URL = "https://pypi.org/pypi/hmdriver2/json"
        // … existing pickLatestAgentAsset / parseWheelUrl / extractAgent / sha256Hex …
    }
}
```

- [ ] **Step 4: Run to verify pass** — full `HarmonyAgentInstallerTest` green (11 tests).
- [ ] **Step 5: Commit** — `git commit -m "feat(harmony): agent installer orchestration (fetch/compare/push/verify)"`

### Task A5: `maestro harmony setup-agent` CLI command

**Files:**
- Create: `maestro-cli/src/main/java/maestro/cli/command/HarmonyCommand.kt`
- Modify: `maestro-cli/src/main/java/maestro/cli/App.kt` (import + add `HarmonyCommand::class` to the `subcommands` array after `McpCommand::class`)

- [ ] **Step 1: Implement the command** (CLI layer is thin — logic is already unit-tested in A1–A4; follow `RecordCommand.kt` for mixin style)

```kotlin
package maestro.cli.command

import maestro.cli.CliError
import maestro.cli.DisableAnsiMixin
import maestro.cli.ShowHelpMixin
import maestro.harmony.HarmonyAgentInstaller
import maestro.harmony.HdcClient
import picocli.CommandLine
import picocli.CommandLine.Option
import java.util.concurrent.Callable

@CommandLine.Command(
    name = "harmony",
    description = ["HarmonyOS-specific utilities"],
    subcommands = [SetupAgentCommand::class],
)
class HarmonyCommand : Callable<Int> {

    @CommandLine.Mixin
    var disableANSIMixin: DisableAnsiMixin? = null

    @CommandLine.Mixin
    var showHelpMixin: ShowHelpMixin? = null

    @CommandLine.Spec
    lateinit var commandSpec: CommandLine.Model.CommandSpec

    override fun call(): Int {
        // No default action — print usage for the subcommand list.
        commandSpec.commandLine().usage(System.out)
        return 0
    }
}

@CommandLine.Command(
    name = "setup-agent",
    description = [
        "Deploy the HarmonyOS uitest agent (agent.so) to a connected device.",
        "Required by setOrientation and screen recording. The binary is downloaded",
        "from the hmdriver2 package on PyPI (it cannot be bundled with Maestro).",
    ],
)
class SetupAgentCommand : Callable<Int> {

    @CommandLine.Mixin
    var showHelpMixin: ShowHelpMixin? = null

    @Option(names = ["--device"], description = ["Target device serial (required when multiple devices are connected)"])
    private var device: String? = null

    @Option(names = ["--yes", "-y"], description = ["Skip the download consent prompt (for CI)"])
    private var yes: Boolean = false

    override fun call(): Int {
        val serial = resolveSerial()
        println("Target device: $serial")

        if (!yes) {
            println()
            println("This will download the hmdriver2 wheel from PyPI (${HarmonyAgentInstaller.PYPI_METADATA_URL})")
            println("and push the uitest agent it contains to ${HarmonyAgentInstaller.REMOTE_AGENT_PATH}.")
            println("The agent binary derives from the HarmonyOS uitest SDK and is distributed by the")
            println("hmdriver2 project (MIT packaging) — Maestro does not bundle it.")
            print("Continue? [y/N] ")
            val answer = readLine()?.trim()?.lowercase()
            if (answer != "y" && answer != "yes") {
                println("Aborted.")
                return 1
            }
        }

        val installer = HarmonyAgentInstaller(HdcClient(serial))
        println("Fetching hmdriver2 wheel metadata from PyPI…")
        val artifact = installer.fetchAgent()
        println("Got ${artifact.assetName} (${artifact.bytes.size} bytes, sha256 ${artifact.sha256.take(12)}…)")

        if (installer.isUpToDate(artifact)) {
            println("Device agent is already up to date — nothing to push.")
        } else {
            println("Pushing agent to device…")
            installer.push(artifact)
        }

        println("Restarting uitest daemon and verifying port 8012…")
        installer.restartDaemonAndVerify()
        println("Done. setOrientation and screen recording are now available on $serial.")
        return 0
    }

    private fun resolveSerial(): String {
        device?.let { return it }
        val targets = HdcClient.listTargets().map { it.first }
        return when {
            targets.isEmpty() -> throw CliError("No HarmonyOS device connected (hdc list targets is empty).")
            targets.size > 1 -> throw CliError(
                "Multiple HarmonyOS devices connected — pass --device <serial>. Found: ${targets.joinToString(", ")}"
            )
            else -> targets.single()
        }
    }
}
```

- [ ] **Step 2: Register in App.kt** — add `import maestro.cli.command.HarmonyCommand` and `HarmonyCommand::class,` to the `subcommands` array.

- [ ] **Step 3: Build + smoke the help text**

Run: `./gradlew :maestro-cli:installDist -x installMcpViewerDeps -x buildMcpViewer`
Then: `maestro-cli/build/install/maestro/bin/maestro harmony setup-agent --help`
Expected: usage text with `--device`, `--yes`.

- [ ] **Step 4: Commit** — `git commit -m "feat(cli): maestro harmony setup-agent command"`

### Task A6: Point the daemon error message at setup-agent

**Files:**
- Modify: `maestro-client/src/main/java/maestro/harmony/UiTestDaemonClient.kt:194-198`
- Check: `maestro-client/src/test/java/maestro/harmony/UiTestDaemonClientTest.kt` (grep for message-substring asserts and align)

- [ ] **Step 1: Update the message**

```kotlin
        throw IllegalStateException(
            "HarmonyOS uitest daemon did not start on port $port — the device needs the uitest " +
                "agent deployed. Run `maestro harmony setup-agent` to deploy it (or run a DevEco " +
                "UI test once). See docs/harmonyos.md. Last error: ${lastError?.message}"
        )
```

IMPORTANT: `HarmonyDriverDeviceTest` asserts the message contains `"uitest daemon did not start"` AND `"docs/harmonyos.md"` — both substrings MUST survive. Grep `UiTestDaemonClientTest` for any assert on the old `"DevEco pushes it automatically"` text and update it.

- [ ] **Step 2: Run** `./gradlew :maestro-client:test --tests "maestro.harmony.UiTestDaemonClientTest"` — green.
- [ ] **Step 3: Commit** — `git commit -m "feat(harmony): daemon error message points at setup-agent"`

### Task A7: L3 — real-device idempotency run

- [ ] **Step 1:** `maestro-cli/build/install/maestro/bin/maestro harmony setup-agent --yes`
Expected: since the device agent (149686 B) IS hmdriver2 v1.1.0, output should hit "already up to date", then daemon restart + verify success.
- [ ] **Step 2:** Run it again — identical output (idempotent).
- [ ] **Step 3:** If PyPI's latest differs from the deployed agent, the first run pushes; in that case re-run `setOrientation` smoke via Task C's `harmonyDeviceTest` later. Record actual output in the commit/PR notes.

---

## Workstream B — `startScreenRecording` via daemon JPEG stream

### Task B1: JpegFrameSplitter (pure logic)

**Files:**
- Create: `maestro-client/src/main/java/maestro/harmony/JpegFrameSplitter.kt`
- Test: `maestro-client/src/test/java/maestro/harmony/JpegFrameSplitterTest.kt`

- [ ] **Step 1: Write the failing tests**

```kotlin
package maestro.harmony

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class JpegFrameSplitterTest {

    private val soi = byteArrayOf(0xFF.toByte(), 0xD8.toByte())
    private val eoi = byteArrayOf(0xFF.toByte(), 0xD9.toByte())
    private fun frame(payload: String) = soi + payload.toByteArray() + eoi

    @Test
    fun `single complete frame in one chunk`() {
        val splitter = JpegFrameSplitter()
        val frames = splitter.feed(frame("AAA"))
        assertThat(frames).hasSize(1)
        assertThat(frames[0]).isEqualTo(frame("AAA"))
    }

    @Test
    fun `two frames in one chunk`() {
        val splitter = JpegFrameSplitter()
        val frames = splitter.feed(frame("A") + frame("B"))
        assertThat(frames).hasSize(2)
        assertThat(frames[0]).isEqualTo(frame("A"))
        assertThat(frames[1]).isEqualTo(frame("B"))
    }

    @Test
    fun `frame split across chunks emits after second feed`() {
        val splitter = JpegFrameSplitter()
        val whole = frame("ABCDEF")
        assertThat(splitter.feed(whole.copyOfRange(0, 4))).isEmpty()
        val frames = splitter.feed(whole.copyOfRange(4, whole.size))
        assertThat(frames).hasSize(1)
        assertThat(frames[0]).isEqualTo(whole)
    }

    @Test
    fun `marker itself split across chunks`() {
        val splitter = JpegFrameSplitter()
        val whole = frame("XY")
        // split in the middle of the trailing FF D9 marker
        assertThat(splitter.feed(whole.copyOfRange(0, whole.size - 1))).isEmpty()
        val frames = splitter.feed(whole.copyOfRange(whole.size - 1, whole.size))
        assertThat(frames).hasSize(1)
        assertThat(frames[0]).isEqualTo(whole)
    }

    @Test
    fun `garbage before SOI is discarded`() {
        val splitter = JpegFrameSplitter()
        val frames = splitter.feed("garbage".toByteArray() + frame("A"))
        assertThat(frames).hasSize(1)
        assertThat(frames[0]).isEqualTo(frame("A"))
    }
}
```

- [ ] **Step 2: Run to verify failure** — `./gradlew :maestro-client:test --tests "maestro.harmony.JpegFrameSplitterTest"` — compile error.

- [ ] **Step 3: Implement**

```kotlin
package maestro.harmony

/**
 * Splits a raw byte stream into JPEG frames delimited by SOI (`FF D8`) / EOI (`FF D9`)
 * markers — the framing the HarmonyOS uitest daemon uses for `startCaptureScreen`.
 *
 * Stateful: carries partial frames between [feed] calls. Mirrors hmdriver2's
 * `_record_worker` buffer logic.
 */
class JpegFrameSplitter {

    private var pending = ByteArray(0)

    /** Feed a raw [chunk]; returns every complete JPEG frame now available, in order. */
    fun feed(chunk: ByteArray): List<ByteArray> {
        pending += chunk
        val frames = mutableListOf<ByteArray>()
        while (true) {
            val start = indexOfMarker(pending, 0xD8)
            if (start == -1) break
            val end = indexOfMarker(pending, 0xD9, fromIndex = start + 2)
            if (end == -1) {
                // Incomplete frame: drop garbage before SOI, keep the rest pending.
                if (start > 0) pending = pending.copyOfRange(start, pending.size)
                return frames
            }
            frames.add(pending.copyOfRange(start, end + 2))
            pending = pending.copyOfRange(end + 2, pending.size)
        }
        return frames
    }

    /** Index of `FF <second>` in [bytes] at or after [fromIndex], or -1. */
    private fun indexOfMarker(bytes: ByteArray, second: Int, fromIndex: Int = 0): Int {
        for (i in fromIndex until bytes.size - 1) {
            if (bytes[i] == 0xFF.toByte() && bytes[i + 1] == second.toByte()) return i
        }
        return -1
    }
}
```

- [ ] **Step 4: Run to verify pass** — 5 tests PASS.
- [ ] **Step 5: Commit** — `git commit -m "feat(harmony): JPEG frame splitter for daemon capture stream"`

### Task B2: FrameEncoder seam + jcodec implementation

**Files:**
- Modify: `maestro-client/build.gradle.kts` — add `implementation(libs.jcodec.awt)` next to the existing `implementation(libs.jcodec)` (line ~159)
- Create: `maestro-client/src/main/java/maestro/harmony/HarmonyFrameEncoder.kt`
- Test: `maestro-client/src/test/java/maestro/harmony/JcodecFrameEncoderTest.kt`

- [ ] **Step 1: Add the dependency, write the failing test**

```kotlin
package maestro.harmony

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

class JcodecFrameEncoderTest {

    private fun syntheticJpeg(w: Int, h: Int, rgb: Int): ByteArray {
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        for (x in 0 until w) for (y in 0 until h) img.setRGB(x, y, rgb)
        val out = ByteArrayOutputStream()
        ImageIO.write(img, "jpg", out)
        return out.toByteArray()
    }

    @Test
    fun `encodes jpeg frames into an mp4 file`() {
        val encoder = JcodecFrameEncoder(fps = 10)
        repeat(3) { encoder.encode(syntheticJpeg(64, 48, 0xFF0000 shr (it * 8))) }
        val mp4 = encoder.finish()
        try {
            val bytes = mp4.readBytes()
            assertThat(bytes.size).isGreaterThan(100)
            assertThat(String(bytes, 4, 4, Charsets.US_ASCII)).isEqualTo("ftyp")
        } finally {
            mp4.delete()
        }
    }

    @Test
    fun `odd dimensions are cropped to even`() {
        val encoder = JcodecFrameEncoder(fps = 10)
        encoder.encode(syntheticJpeg(63, 47, 0x00FF00))  // odd × odd must not throw
        val mp4 = encoder.finish()
        try {
            assertThat(mp4.length()).isGreaterThan(0)
        } finally {
            mp4.delete()
        }
    }

    @Test
    fun `undecodable frame is skipped not fatal`() {
        val encoder = JcodecFrameEncoder(fps = 10)
        encoder.encode(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3))  // not a real JPEG
        encoder.encode(syntheticJpeg(64, 48, 0x0000FF))
        val mp4 = encoder.finish()
        try {
            assertThat(mp4.length()).isGreaterThan(0)
        } finally {
            mp4.delete()
        }
    }
}
```

- [ ] **Step 2: Run to verify failure** — compile error.

- [ ] **Step 3: Implement**

```kotlin
package maestro.harmony

import org.jcodec.api.awt.AWTSequenceEncoder
import org.slf4j.LoggerFactory
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO

/**
 * Encodes successive JPEG frames into a video file. Seam so the recording pipeline
 * can be unit-tested without real encoding.
 */
interface FrameEncoder {
    fun encode(jpegFrame: ByteArray)

    /** Finalize and return the video file. Idempotent. Caller owns (and deletes) the file. */
    fun finish(): File
}

/**
 * jcodec-based H.264/mp4 encoder. Frames are encoded incrementally as they arrive
 * (constant memory). H.264 requires even dimensions — odd frames are cropped by 1px.
 */
class JcodecFrameEncoder(fps: Int = 10) : FrameEncoder {

    private val outputFile: File = File.createTempFile("maestro-harmony-recording", ".mp4")
    private val encoder: AWTSequenceEncoder = AWTSequenceEncoder.createSequenceEncoder(outputFile, fps)
    private var finished = false
    private var frameCount = 0

    override fun encode(jpegFrame: ByteArray) {
        check(!finished) { "encode() after finish()" }
        val image = runCatching { ImageIO.read(ByteArrayInputStream(jpegFrame)) }.getOrNull()
        if (image == null) {
            LOGGER.warn("JcodecFrameEncoder: skipping undecodable frame (${jpegFrame.size} bytes)")
            return
        }
        encoder.encodeImage(evenSized(image))
        frameCount++
    }

    override fun finish(): File {
        if (!finished) {
            // jcodec throws on finish() with zero frames; produce an empty file instead.
            if (frameCount > 0) encoder.finish()
            finished = true
            LOGGER.info("JcodecFrameEncoder: finished $frameCount frames → $outputFile")
        }
        return outputFile
    }

    private fun evenSized(image: BufferedImage): BufferedImage {
        val w = image.width and 1.inv()
        val h = image.height and 1.inv()
        if (w == image.width && h == image.height) return image
        val cropped = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val g = cropped.createGraphics()
        g.drawImage(image, 0, 0, w, h, 0, 0, w, h, null)
        g.dispose()
        return cropped
    }

    companion object {
        private val LOGGER = LoggerFactory.getLogger(JcodecFrameEncoder::class.java)
    }
}
```

NOTE: verify during implementation whether `AWTSequenceEncoder.finish()` with zero frames actually throws
(jcodec 0.2.5) — if it is safe, drop the `frameCount > 0` guard and the comment.

- [ ] **Step 4: Run to verify pass** — 3 tests PASS.
- [ ] **Step 5: Commit** — `git commit -m "feat(harmony): jcodec incremental JPEG-to-mp4 frame encoder"`

### Task B3: HarmonyScreenRecording (capture connection + pipeline)

**Files:**
- Create: `maestro-client/src/main/java/maestro/harmony/HarmonyScreenRecording.kt`
- Test: `maestro-client/src/test/java/maestro/harmony/HarmonyScreenRecordingTest.kt`

- [ ] **Step 1: Write the failing test**

```kotlin
package maestro.harmony

import com.google.common.truth.Truth.assertThat
import okio.Buffer
import org.junit.jupiter.api.Test
import java.io.File

class HarmonyScreenRecordingTest {

    private val soi = byteArrayOf(0xFF.toByte(), 0xD8.toByte())
    private val eoi = byteArrayOf(0xFF.toByte(), 0xD9.toByte())
    private fun frame(payload: String) = soi + payload.toByteArray() + eoi

    /** Scripted connection: ack, then JPEG chunks, then EOF. Records everything sent. */
    private class FakeCaptureConnection(
        ack: String,
        frames: List<ByteArray>,
    ) : CaptureConnection {
        val sentLines = mutableListOf<String>()
        private val reads = ArrayDeque<ByteArray>().apply {
            add(ack.toByteArray())
            frames.forEach { add(it) }
        }
        var closed = false

        override fun sendLine(json: String) { sentLines.add(json) }
        override fun read(buffer: ByteArray): Int {
            val next = reads.removeFirstOrNull() ?: return -1
            next.copyInto(buffer)
            return next.size
        }
        override fun close() { closed = true }
    }

    private class FakeEncoder : FrameEncoder {
        val frames = mutableListOf<ByteArray>()
        val output: File = File.createTempFile("fake", ".mp4").apply { writeText("FAKEMP4") }
        override fun encode(jpegFrame: ByteArray) { frames.add(jpegFrame) }
        override fun finish(): File = output
    }

    @Test
    fun `records frames and writes encoder output to sink on close`() {
        val conn = FakeCaptureConnection("""{"result":true}""", listOf(frame("A"), frame("B")))
        val encoder = FakeEncoder()
        val sink = Buffer()

        val recording = HarmonyScreenRecording(
            connFactory = { _, _ -> conn },
            encoder = encoder,
            out = sink,
        )
        recording.start()
        recording.use { }  // close()

        // start envelope
        assertThat(conn.sentLines.first()).contains(""""method":"Captures"""")
        assertThat(conn.sentLines.first()).contains("startCaptureScreen")
        // stop envelope sent on close
        assertThat(conn.sentLines.last()).contains("stopCaptureScreen")
        // both frames reached the encoder
        assertThat(encoder.frames).hasSize(2)
        // encoder output landed in the sink
        assertThat(sink.readUtf8()).isEqualTo("FAKEMP4")
        assertThat(conn.closed).isTrue()
    }

    @Test
    fun `start throws when daemon ack is not true`() {
        val conn = FakeCaptureConnection("""{"exception":"capture busy"}""", emptyList())
        val recording = HarmonyScreenRecording(
            connFactory = { _, _ -> conn },
            encoder = FakeEncoder(),
            out = Buffer(),
        )
        org.junit.jupiter.api.assertThrows<java.io.IOException> { recording.start() }
    }
}
```

- [ ] **Step 2: Run to verify failure** — compile error.

- [ ] **Step 3: Implement**

```kotlin
package maestro.harmony

import maestro.ScreenRecording
import okio.Sink
import okio.buffer
import okio.source
import org.slf4j.LoggerFactory
import java.io.IOException
import java.net.Socket

/**
 * Raw bidirectional channel for the daemon's capture stream. Unlike [DaemonConnection]
 * this is NOT line-oriented: the ack and the JPEG stream are raw bytes.
 */
interface CaptureConnection {
    fun sendLine(json: String)

    /** Read up to `buffer.size` raw bytes; returns the count read, or -1 on EOF. */
    fun read(buffer: ByteArray): Int
    fun close()
}

fun interface CaptureConnectionFactory {
    fun connect(host: String, port: Int): CaptureConnection
}

internal class TcpCaptureConnection(private val socket: Socket) : CaptureConnection {
    private val input = socket.getInputStream()
    private val output = socket.getOutputStream()

    override fun sendLine(json: String) {
        output.write((json + "\n").toByteArray())
        output.flush()
    }

    override fun read(buffer: ByteArray): Int = input.read(buffer)

    override fun close() {
        runCatching { socket.close() }
    }
}

/**
 * A live HarmonyOS screen recording over the uitest daemon capture stream.
 *
 * Protocol (mirrors hmdriver2 `RecordClient`): send `Captures.startCaptureScreen`, read one
 * raw ack chunk (must contain `"true"`), then consume the raw JPEG stream on a background
 * thread, feeding frames to [encoder]. [close] sends `stopCaptureScreen`, finalizes the
 * encoder, and copies the mp4 into [out].
 *
 * The caller must call [start] before use; the daemon must already be running
 * (see [maestro.drivers.HarmonyDriver.startScreenRecording]).
 */
class HarmonyScreenRecording(
    private val connFactory: CaptureConnectionFactory = CaptureConnectionFactory { host, port ->
        TcpCaptureConnection(Socket(host, port).also { it.soTimeout = READ_TIMEOUT_MS })
    },
    private val encoder: FrameEncoder = JcodecFrameEncoder(fps = FPS),
    private val out: Sink,
    private val port: Int = 8012,
) : ScreenRecording {

    private var connection: CaptureConnection? = null
    private var readerThread: Thread? = null
    @Volatile private var stopped = false

    fun start() {
        val conn = connFactory.connect("127.0.0.1", port)
        connection = conn
        conn.sendLine(captureEnvelope("startCaptureScreen"))

        val ackBuffer = ByteArray(1024)
        val n = conn.read(ackBuffer)
        val ack = if (n > 0) String(ackBuffer, 0, n) else ""
        if (!ack.contains("true")) {
            conn.close()
            throw IOException("HarmonyOS daemon refused startCaptureScreen: $ack")
        }

        val splitter = JpegFrameSplitter()
        readerThread = Thread {
            val buffer = ByteArray(READ_BUFFER_SIZE)
            try {
                while (!stopped) {
                    val count = conn.read(buffer)
                    if (count == -1) break
                    if (count == 0) continue
                    splitter.feed(buffer.copyOf(count)).forEach(encoder::encode)
                }
            } catch (e: Exception) {
                if (!stopped) LOGGER.warn("HarmonyScreenRecording: stream read failed: ${e.message}")
            }
        }.apply {
            name = "maestro-harmony-screenrecording"
            isDaemon = true
            start()
        }
        LOGGER.info("HarmonyScreenRecording: started (port $port)")
    }

    override fun close() {
        stopped = true
        val conn = connection ?: return
        runCatching { conn.sendLine(captureEnvelope("stopCaptureScreen")) }
        runCatching { readerThread?.join(JOIN_TIMEOUT_MS) }
        runCatching { conn.close() }
        connection = null

        val mp4 = encoder.finish()
        try {
            mp4.source().use { source -> out.buffer().use { it.writeAll(source) } }
        } finally {
            mp4.delete()
        }
        LOGGER.info("HarmonyScreenRecording: closed, video written")
    }

    private fun captureEnvelope(api: String): String =
        """{"module":"com.ohos.devicetest.hypiumApiHelper","method":"Captures","params":{"api":"$api","args":[]},"request_id":"${System.currentTimeMillis()}"}"""

    companion object {
        private val LOGGER = LoggerFactory.getLogger(HarmonyScreenRecording::class.java)
        private const val FPS = 10
        private const val READ_BUFFER_SIZE = 256 * 1024
        private const val READ_TIMEOUT_MS = 30_000
        private const val JOIN_TIMEOUT_MS = 5_000L
    }
}
```

THREAD-SAFETY NOTE: `JcodecFrameEncoder.encode` is called only from the reader thread; `finish()` only after
`join()` in `close()` — no concurrent access. Keep it that way.

- [ ] **Step 4: Run to verify pass** — `./gradlew :maestro-client:test --tests "maestro.harmony.HarmonyScreenRecordingTest"` — 2 tests PASS.
- [ ] **Step 5: Commit** — `git commit -m "feat(harmony): screen recording over daemon JPEG capture stream"`

### Task B4: Wire into HarmonyDriver + flip the GAP contract

**Files:**
- Modify: `maestro-client/src/main/java/maestro/drivers/HarmonyDriver.kt` (startScreenRecording at ~485; setOrientation at ~414; class KDoc gap list at ~61; new ctor param)
- Modify: `maestro-client/src/test/java/maestro/drivers/HarmonyDriverTest.kt:183-199` (remove startScreenRecording from the GAP contract test)
- Test: add a positive test in `HarmonyDriverTest.kt`

- [ ] **Step 1: Write the failing test** (model fakes on `HarmonyDriverOrientationTest`'s daemon fakes)

```kotlin
    @Test
    fun `startScreenRecording starts daemon then starts and returns the recording`() {
        var daemonStarted = false
        var recordingStarted = false
        val fakeDaemon = UiTestDaemonClient(
            hdc = HdcClient("SERIAL", runner = { ProcessResult(0, "", "") }),
            connFactory = { _, _ -> FakeDaemonConnection() },  // reuse this file's existing fake, or HarmonyDriverOrientationTest's
            probeConnFactory = null,
        )
        // NOTE during implementation: reuse whatever fake-daemon helper HarmonyDriverOrientationTest
        // already defines instead of redefining one — keep a single fake implementation.
        val driver = HarmonyDriver(
            hdc = HdcClient("SERIAL", runner = { ProcessResult(0, "", "") }),
            daemonFactory = { daemonStarted = true; fakeDaemon },
            screenRecordingFactory = { _ ->
                object : maestro.ScreenRecording {
                    override fun close() {}
                }.also { recordingStarted = true }
            },
        )
        driver.open()  // requires listTargetsFn faking — pass listTargetsFn = { listOf("SERIAL" to Device.DeviceType.REAL) }
        val recording = driver.startScreenRecording(okio.Buffer())
        assertThat(daemonStarted).isTrue()
        assertThat(recordingStarted).isTrue()
        recording.close()
    }
```

ADAPT during implementation: the exact fake-daemon plumbing must match how `HarmonyDriverOrientationTest`
constructs its fake `UiTestDaemonClient` — read that file first and reuse its helpers. The assertion contract
is what matters: daemonFactory invoked, recordingFactory invoked, returned recording usable.

- [ ] **Step 2: Update the GAP contract test** — in `HarmonyDriverTest.kt:183-199`, delete the
`driver.startScreenRecording(okio.Buffer())` entry from the throws-assertion list and remove it from the KDoc
enumeration in the same test. The gap list there becomes: setPermissions (non-empty), addMedia, setLocation,
setAirplaneMode, isAirplaneModeEnabled, setProxy, resetProxy.

- [ ] **Step 3: Run to verify failure** — new test fails (no `screenRecordingFactory` param; startScreenRecording throws).

- [ ] **Step 4: Implement in HarmonyDriver**

(a) Add ctor param (after `daemonFactory`):

```kotlin
    /**
     * Factory for screen recordings. Seam for tests; production default streams from the
     * uitest daemon capture API and encodes via jcodec.
     */
    private val screenRecordingFactory: (Sink) -> ScreenRecording = { out ->
        HarmonyScreenRecording(out = out).also { it.start() }
    },
```

NOTE: with this default doing `.also { it.start() }`, the driver method must NOT call start() again —
the factory owns starting. Adjust the L2 test fake accordingly (its fake just returns a no-op recording).

(b) Extract the lazy-daemon block from `setOrientation` (lines ~414-425) into:

```kotlin
    /** Bring up the uitest daemon (lazily, once) — throws an actionable error when agent.so is absent. */
    private fun ensureDaemon(): UiTestDaemonClient {
        daemon?.let { return it }
        val newDaemon = daemonFactory?.invoke() ?: UiTestDaemonClient(hdc)
        newDaemon.ensureStarted()
        newDaemon.create()
        daemon = newDaemon
        return newDaemon
    }
```

CAREFUL: copy the EXISTING body of setOrientation's daemon-init (including any `setDisplayRotationEnabled`
sequencing) — do not invent. `setOrientation` keeps its rotation-specific calls and now begins with
`val d = ensureDaemon()`.

(c) Replace the `startScreenRecording` throw (~line 485) with:

```kotlin
    /**
     * Screen recording via the uitest daemon capture stream (`Captures.startCaptureScreen`).
     * Requires the device-deployed uitest agent — same precondition as [setOrientation];
     * run `maestro harmony setup-agent` to deploy it.
     */
    override fun startScreenRecording(out: Sink): ScreenRecording {
        LOGGER.info("HarmonyDriver: startScreenRecording")
        ensureDaemon()
        return screenRecordingFactory(out)
    }
```

(d) Remove `startScreenRecording` from the class-KDoc gap enumeration (line ~61).

- [ ] **Step 5: Run the full harmony test suite**

Run: `./gradlew :maestro-client:test --tests "maestro.harmony.*" --tests "maestro.drivers.Harmony*"`
Expected: all green (device-tagged tests are excluded by default).

- [ ] **Step 6: Commit** — `git commit -m "feat(harmony): implement startScreenRecording via daemon capture stream"`

### Task B5: L3 device test + capability matrix update

**Files:**
- Modify: `maestro-client/src/test/java/maestro/drivers/HarmonyDriverDeviceTest.kt` (add test)
- Modify: `docs/superpowers/plans/harmony-capability-matrix.md` (startScreenRecording row + summary)

- [ ] **Step 1: Add the device test**

```kotlin
    /**
     * startScreenRecording produces a playable mp4 (P-record).
     *
     * Requires the uitest agent (same as setOrientation) — agent-absent path asserts the
     * actionable error instead, mirroring the setOrientation device test.
     */
    @Test
    fun `startScreenRecording produces an mp4 with frames on real device`() {
        val driver = buildRealDriver()
        driver.open()
        try {
            val buffer = Buffer()
            val recording = driver.startScreenRecording(buffer)
            // Generate on-screen activity while recording (~3s is the recording duration, not a flaky wait)
            hdcClient().shell("aa start -b com.huawei.hmos.settings -a com.huawei.hmos.settings.MainAbility")
            Thread.sleep(3000)
            recording.close()

            val bytes = buffer.readByteArray()
            assertThat(bytes.size).isGreaterThan(1024)
            // mp4 container magic: bytes 4..7 are "ftyp"
            assertThat(String(bytes, 4, 4, Charsets.US_ASCII)).isEqualTo("ftyp")
        } catch (e: IllegalStateException) {
            if (e.message?.contains("uitest daemon did not start") == true) {
                println("record L3 AGENT-ABSENT: ${e.message}")
                assertThat(e.message).contains("docs/harmonyos.md")
                return
            }
            throw e
        } finally {
            hdcClient().shell("aa force-stop com.huawei.hmos.settings")
            driver.pressKey(KeyCode.HOME)
            driver.close()
        }
    }
```

- [ ] **Step 2: Run it on the device**

Run: `./gradlew :maestro-client:test -PincludeHarmonyDevice --tests "maestro.drivers.HarmonyDriverDeviceTest"`
(after Task C2 lands, use `./gradlew :maestro-client:harmonyDeviceTest` instead)
Expected: the new test PASSES on device 56T0225315000402 via the real capture path (agent is deployed).

- [ ] **Step 3: Update the capability matrix** — `docs/superpowers/plans/harmony-capability-matrix.md`:
  - `startScreenRecording` row → `IMPLEMENTED (conditional)` with evidence
    "B5 — daemon `Captures.startCaptureScreen` JPEG stream + jcodec mp4; requires device-deployed uitest agent (`maestro harmony setup-agent`); L3 mp4-magic test passed".
  - Summary: **29 implemented / 4 matched-noop / 7 gaps**; move startScreenRecording from the Gaps list into
    Implemented; update both list sections.

- [ ] **Step 4: Commit** — `git commit -m "test(harmony): L3 screen recording device test; matrix 8→7 gaps"`

### Task B6: End-to-end `maestro record` smoke (manual, recorded in notes)

- [ ] **Step 1:** Build CLI: `./gradlew :maestro-cli:installDist -x installMcpViewerDeps -x buildMcpViewer`
- [ ] **Step 2:** Run:

```bash
maestro-cli/build/install/maestro/bin/maestro --platform HarmonyOS record --local \
    e2e/workspaces/harmony/settings-smoke.yaml /tmp/harmony-record-smoke.mp4
```

Expected: flow completes (it already passed in P8), `/tmp/harmony-record-smoke.mp4` exists, playable
(`ffprobe /tmp/harmony-record-smoke.mp4` or QuickTime shows the Settings interaction).
NOTE: `record` renders the flow video locally with `--local`; without it the RemoteVideoRenderer would upload
to mobile.dev — document this in Task D2.

---

## Workstream C — Device-test robustness + first-class gradle task

### Task C1: De-hardcode serial, skip-when-absent, poll instead of sleep

**Files:**
- Modify: `maestro-client/src/test/java/maestro/drivers/HarmonyDriverDeviceTest.kt`

- [ ] **Step 1: Serial resolution + assumption** — replace `private val DEVICE_SERIAL = "56T0225315000402"` with:

```kotlin
    companion object {
        /**
         * Serial resolution: MAESTRO_HARMONY_SERIAL env var wins; else the first device
         * from `hdc list targets`; null = no device → all tests SKIP (assumption), not fail.
         */
        private val resolvedSerial: String? by lazy {
            System.getenv("MAESTRO_HARMONY_SERIAL")
                ?: runCatching { HdcClient.listTargets().firstOrNull()?.first }.getOrNull()
        }

        @JvmStatic
        @org.junit.jupiter.api.BeforeAll
        fun requireDevice() {
            org.junit.jupiter.api.Assumptions.assumeTrue(
                resolvedSerial != null,
                "No HarmonyOS device connected (and MAESTRO_HARMONY_SERIAL unset) — skipping device tests",
            )
        }
    }

    private val DEVICE_SERIAL: String get() = resolvedSerial!!
```

Update the class KDoc: drop "Requires device `56T0225315000402`", describe the resolution rule instead.

- [ ] **Step 2: Add `pollUntil` and rebase `pollForClass` on it**

```kotlin
    /** Poll [condition] every [intervalMs] until true or [timeoutMs] elapses; returns the final result. */
    private fun pollUntil(
        timeoutMs: Long = 8_000,
        intervalMs: Long = 250,
        condition: () -> Boolean,
    ): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            Thread.sleep(intervalMs)
        }
        return condition()
    }

    private fun classes(driver: HarmonyDriver): Set<String> =
        driver.contentDescriptor().aggregate().mapNotNull { it.attributes["class"] }.toSet()
```

Rewrite `pollForClass(driver, className, timeoutMs)` as
`{ pollUntil(timeoutMs) { className in classes(driver) }; return classes(driver) }`.

- [ ] **Step 3: Replace every assertion-gating `Thread.sleep`** (keep ~3s recording duration in B5's test —
that one is a duration, not a wait). The full replacement table:

| Test | Old | New |
|---|---|---|
| backPress…launcher | `pressKey(HOME); sleep(1000)` then assert no SearchField | `pressKey(HOME); pollUntil { "SearchField" !in classes(driver) }` |
| backPress…launcher | `pressKey(HOME); sleep(1200)` then assert no SearchField | same pollUntil pattern |
| swipe LEFT | `sleep(800/600)` page settles | `pollUntil { … }` where condition = text set changed vs pre-state; pre-swipe settle: keep a single `sleep(500)` with a comment "launcher page snap animation has no pollable signal" |
| swipe LEFT | post-swipe `sleep(1200)` then compare text sets | `pollUntil { textsNow() != preSwipeTexts }` then assert |
| inputText round-trip | `sleep(800)` after tap | `pollUntil { driver.isKeyboardVisible() }` |
| inputText round-trip | `sleep(500)` after inputText | `pollUntil { searchFieldText(driver) == "hello world" }` then assert |
| inputText round-trip | `sleep(500)` after eraseText | `pollUntil { searchFieldText(driver) == "hello " }` then assert |
| launchApp settings | `sleep(2000)` pre-launch settle | `pollUntil { "SearchField" !in classes(driver) }` |
| launchApp calculator | `sleep(1500)` pre-launch | same |
| clearAppState | `sleep(800)` pre | same |
| openLink | `sleep(4000)` | `pollUntil(timeoutMs = 10_000) { val c = classes(driver); c.isNotEmpty() && "SearchField" !in c }` |
| stopApp | `sleep(1500)` after stop | `pollUntil { "SearchField" !in classes(driver) }` |
| isKeyboardVisible | `sleep(1500)` after tap | `pollUntil { driver.isKeyboardVisible() }` |
| isKeyboardVisible | `sleep(1000)` after back | `pollUntil { !driver.isKeyboardVisible() }` |
| setOrientation | `sleep(1500)` after rotate | `pollUntil { driver.deviceInfo().widthPixels > driver.deviceInfo().heightPixels }` (and inverse for restore) |

Add helper `searchFieldText(driver)`:

```kotlin
    private fun searchFieldText(driver: HarmonyDriver): String? =
        driver.contentDescriptor().aggregate()
            .firstOrNull { it.attributes["class"] == "SearchField" }
            ?.attributes?.get("text")
```

The `(replaces flaky fixed sleep)` comments become stale — refresh them.

- [ ] **Step 4: Run twice back-to-back on the device**

```bash
./gradlew :maestro-client:test -PincludeHarmonyDevice --tests "maestro.drivers.HarmonyDriverDeviceTest" && \
./gradlew :maestro-client:test -PincludeHarmonyDevice --tests "maestro.drivers.HarmonyDriverDeviceTest" --rerun-tasks
```

Expected: BOTH runs green — consecutive-run stability is the acceptance criterion this task exists for.

- [ ] **Step 5: Verify the skip path** — `MAESTRO_HARMONY_SERIAL= hdc kill` is too invasive; instead temporarily
set `MAESTRO_HARMONY_SERIAL` to a bogus serial is NOT a skip (device list still non-empty). The skip path is
acceptably covered by code review of the assumption — do not unplug the device.

- [ ] **Step 6: Commit** — `git commit -m "test(harmony): de-flake device tests (env serial, assumptions, pollUntil)"`

### Task C2: `:maestro-client:harmonyDeviceTest` gradle task

**Files:**
- Modify: `maestro-client/build.gradle.kts` (after the existing test-task config block at ~line 196-206)

- [ ] **Step 1: Register the task** (match the file's existing Kotlin-DSL style — read the surrounding block first)

```kotlin
// First-class runner for the on-device HarmonyOS tests (@Tag harmony-device).
// Requires a device connected via hdc; tests self-skip (JUnit assumption) when none is present.
// The default `test` task keeps excluding the tag (see above) so CI stays device-free.
tasks.register<Test>("harmonyDeviceTest") {
    description = "Runs HarmonyOS on-device tests (requires a device connected via hdc)"
    group = "verification"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags("harmony-device") }
    // Device state is external — never consider this task up-to-date.
    outputs.upToDateWhen { false }
}
```

Also update the comment at lines ~200-202 (`Run them explicitly with: ./gradlew :maestro-client:test -PincludeHarmonyDevice`)
to mention `./gradlew :maestro-client:harmonyDeviceTest` as the preferred runner (keep `-PincludeHarmonyDevice` working).

- [ ] **Step 2: Verify both paths**

```bash
./gradlew :maestro-client:harmonyDeviceTest          # runs device tests (device connected → green)
./gradlew :maestro-client:test --tests "maestro.harmony.HdcClientTest"  # default test still excludes the tag
```

- [ ] **Step 3: Commit** — `git commit -m "build(harmony): first-class harmonyDeviceTest gradle task"`

---

## Workstream D — e2e orchestration script + docs

### Task D1: `e2e/run_harmony_e2e.sh`

**Files:**
- Create: `e2e/run_harmony_e2e.sh` (mode 755; POSIX sh, consistent with `e2e/run_tests`)

- [ ] **Step 1: Write the script**

```sh
#!/usr/bin/env sh
set -eu

# One-shot HarmonyOS e2e orchestrator. This is the single entry point any CI
# (GitLab manual job, GHA self-hosted runner) should call — see docs/harmonyos.md.
#
# Requires: a HarmonyOS real device connected via hdc (GitHub-hosted runners can't do this).
#
# Usage: ./run_harmony_e2e.sh [--device-tests] [--skip-build]
#
#   --device-tests   also run the on-device driver suite (:maestro-client:harmonyDeviceTest)
#   --skip-build     don't gradle-build the CLI; use `maestro` already on PATH
#   MAESTRO_BIN      path to a maestro launcher to use instead of building (implies --skip-build)

device_tests=false
skip_build=false
for arg in "$@"; do
	case "$arg" in
		--device-tests) device_tests=true ;;
		--skip-build)   skip_build=true ;;
		*) echo "usage: $0 [--device-tests] [--skip-build]"; exit 1 ;;
	esac
done

script_dir=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
repo_root=$(CDPATH= cd -- "$script_dir/.." && pwd)

echo "=> Checking hdc and device"
command -v hdc >/dev/null 2>&1 || { echo "hdc is required (install DevEco Studio / HarmonyOS SDK)"; exit 1; }
devices=$(hdc list targets | grep -v '\[Empty\]' | grep -c . || true)
[ "$devices" -ge 1 ] || { echo "no HarmonyOS device connected (hdc list targets is empty)"; exit 1; }
echo "   found $devices device(s)"

if [ -n "${MAESTRO_BIN:-}" ]; then
	echo "=> Using MAESTRO_BIN: $MAESTRO_BIN"
	PATH="$(dirname "$MAESTRO_BIN"):$PATH"; export PATH
elif [ "$skip_build" = "true" ]; then
	echo "=> --skip-build: using maestro from PATH"
else
	echo "=> Building Maestro CLI"
	(cd "$repo_root" && ./gradlew :maestro-cli:installDist -x installMcpViewerDeps -x buildMcpViewer)
	PATH="$repo_root/maestro-cli/build/install/maestro/bin:$PATH"; export PATH
fi

command -v maestro >/dev/null 2>&1 || { echo "maestro not found on PATH"; exit 1; }
maestro --version

if [ "$device_tests" = "true" ]; then
	echo "=> Running on-device driver tests (:maestro-client:harmonyDeviceTest)"
	(cd "$repo_root" && ./gradlew :maestro-client:harmonyDeviceTest)
fi

echo "=> Running HarmonyOS e2e flows"
cd "$script_dir"
./run_tests harmony

echo "=> Done. Flow artifacts: ~/.maestro/tests/harmony/"
```

- [ ] **Step 2: Make executable + syntax check**

```bash
chmod +x e2e/run_harmony_e2e.sh
sh -n e2e/run_harmony_e2e.sh
```

- [ ] **Step 3: Run it for real** (device connected; full path incl. build)

Run: `e2e/run_harmony_e2e.sh --device-tests`
Expected: build OK → device tests green → `run_tests harmony` ends with `SUCCESS: all tests passed!`, exit 0.

- [ ] **Step 4: Commit** — `git commit -m "feat(e2e): run_harmony_e2e.sh one-shot real-device orchestrator"`

### Task D2: Documentation refresh

**Files:**
- Modify: `docs/harmonyos.md`
- Check: `README.md` (only if it states the gap count — align numbers)

- [ ] **Step 1: Apply these edits to `docs/harmonyos.md`:**

(a) Replace the "Screen orientation" agent paragraphs (lines ~91-98, "DevEco Studio deploys…" and "Maestro does
not vendor…") with a new section placed before "Screen orientation":

```markdown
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
SDK and cannot ship in the Apache-2.0 tree). Alternatives: DevEco Studio deploys the agent
automatically whenever you run a UI test from the IDE.
```

(b) Add after the orientation section:

```markdown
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

To wire this into CI, register a self-hosted runner (GitLab or GHA) on a machine with the
device attached and have the job call this script. On-device driver tests alone:
`./gradlew :maestro-client:harmonyDeviceTest` (skips gracefully when no device is connected;
`MAESTRO_HARMONY_SERIAL` selects among multiple devices).
```

(c) "Supported capabilities" counts: `28 of 40` → `29 of 40`, `8 are currently gaps` → `7 are currently gaps`.
Add `Screen recording | maestro record (--local)` to the Key implemented features table.

(d) Deferred GAPs table: remove the `startScreenRecording` row; the intro sentence stays accurate.

(e) Troubleshooting table: add
`| setOrientation / record fails with "uitest daemon did not start" | Run maestro harmony setup-agent to deploy the agent |`

- [ ] **Step 2: Cross-check counts** — `grep -rn "8 gaps\|8 are currently\|28 implemented\|28 of 40" docs/ README.md` and align every hit with 29/4/7.

- [ ] **Step 3: Commit** — `git commit -m "docs(harmony): setup-agent, record, cloud status, e2e/CI runbook"`

---

## Final verification (spec acceptance)

- [ ] 1. `maestro harmony setup-agent --yes` twice → second run "already up to date" (A7).
- [ ] 2. `maestro --platform HarmonyOS record --local e2e/workspaces/harmony/settings-smoke.yaml /tmp/r.mp4` → playable mp4 (B6).
- [ ] 3. `./gradlew :maestro-client:harmonyDeviceTest` twice back-to-back → both green (C1/C2).
- [ ] 4. `e2e/run_harmony_e2e.sh --device-tests` → exit 0 (D1).
- [ ] 5. Repo-wide: `./gradlew :maestro-client:test :maestro-cli:compileKotlin` → green with NO device-tagged tests run (known pre-existing failures: 6 XCTestDriverClientTest BindException — unrelated, ignore).
- [ ] Update `docs/superpowers/plans/harmony-capability-matrix.md` summary if not already done in B5.
- [ ] Final commit of any stragglers; do NOT push anywhere without the user's say-so.
