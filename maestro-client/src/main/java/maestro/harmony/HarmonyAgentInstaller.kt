/*
 *
 *  Copyright (c) 2022 mobile.dev inc.
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 *
 *
 */

package maestro.harmony

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * Installs the native `agent.so` required by the HarmonyOS uitest daemon onto a device.
 *
 * ### Why this class exists
 * The uitest daemon launched by `uitest start-daemon singleness` depends on a native
 * `agent.so` at `/data/local/tmp/agent.so` on the device. Maestro cannot vendor that
 * binary in its Apache-2.0 source tree because the binary derives from the HarmonyOS SDK
 * (a proprietary artifact). Instead, this class performs a **user-initiated fetch**: it
 * downloads the `hmdriver2` Python wheel from PyPI on the user's machine, extracts the
 * versioned agent asset bundled inside, and pushes it to the device via `hdc file send`.
 *
 * ### Typical call sequence (performed by the `maestro harmony setup-agent` CLI command)
 * 1. [fetchAgent]              — download wheel from PyPI, extract newest `uitest_agent_v*.so`
 * 2. [isUpToDate]              — compare SHA-256 with the copy already on device (skip if equal)
 * 3. [push]                    — write bytes to device, chmod 755
 * 4. [restartDaemonAndVerify]  — kill any stale in-memory daemon, start fresh, confirm port 8012
 */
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

    /**
     * Download the hmdriver2 wheel from PyPI and extract the newest agent.
     *
     * Fetches the JSON metadata from [pypiMetadataUrl], resolves the wheel URL,
     * downloads the wheel into a temp file, and returns the extracted [AgentArtifact].
     * The temp file is deleted before this method returns.
     */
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

    /**
     * Returns `true` iff the device already has a byte-identical agent (SHA-256 match).
     *
     * Runs `sha256sum /data/local/tmp/agent.so` on the device via [HdcClient.shell].
     * Returns `false` if the file is missing, the exit code is non-zero, or any
     * other error occurs.
     */
    fun isUpToDate(artifact: AgentArtifact): Boolean = runCatching {
        hdc.shell("sha256sum $REMOTE_AGENT_PATH").trim().split(Regex("\\s+")).first() == artifact.sha256
    }.getOrDefault(false)

    /**
     * Push [artifact] bytes to [REMOTE_AGENT_PATH] on the device and make it executable.
     *
     * Writes the bytes to a local temp file, transfers it with `hdc file send`, then
     * runs `chmod 755` on the remote path. The local temp file is deleted afterwards.
     */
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

    /**
     * Kill any stale daemon (it may hold the OLD agent in memory), then start the daemon
     * and verify it responds on port 8012. The verification port-forward is removed
     * afterwards; driver sessions re-establish their own.
     */
    fun restartDaemonAndVerify() {
        killStaleDaemons()
        daemonVerifier()
    }

    /**
     * Kill running `uitest start-daemon` processes with SIGKILL.
     *
     * SIGTERM is denied by the device policy for the daemonized process (verified
     * on-device: `pkill: TERM->…: Permission denied`), so pkill/kill default signals
     * cannot work. We parse `ps -ef` for the daemon command line and `kill -9` each
     * pid — the same approach hmdriver2 uses. Best-effort: no daemon running is fine,
     * and one-shot `uitest dumpLayout`/`screenCap` invocations are NOT matched (their
     * command lines don't contain "start-daemon").
     */
    private fun killStaleDaemons() {
        runCatching {
            hdc.shell("ps -ef").lines()
                .filter { it.contains("uitest start-daemon") }
                .mapNotNull { it.trim().split(Regex("\\s+")).getOrNull(1) }
                .forEach { pid -> runCatching { hdc.shell("kill -9 $pid") } }
        }
    }

    companion object {
        /** Remote path where the agent binary must reside for `uitest start-daemon` to work. */
        const val REMOTE_AGENT_PATH = "/data/local/tmp/agent.so"

        /** PyPI JSON API endpoint for the `hmdriver2` package. */
        const val PYPI_METADATA_URL = "https://pypi.org/pypi/hmdriver2/json"

        private val AGENT_ENTRY_REGEX =
            Regex("""hmdriver2/assets/uitest_agent_v([0-9]+(?:\.[0-9]+)*)\.so""")

        private val VERSION_COMPARATOR = Comparator<List<Int>> { a, b ->
            for (i in 0 until maxOf(a.size, b.size)) {
                val cmp = (a.getOrElse(i) { 0 }).compareTo(b.getOrElse(i) { 0 })
                if (cmp != 0) return@Comparator cmp
            }
            0
        }

        private val MAPPER = jacksonObjectMapper()

        /**
         * Pick the highest-versioned agent asset entry from wheel [entryNames], or `null`
         * if no entry matches `hmdriver2/assets/uitest_agent_v*.so`.
         *
         * Version segments are compared numerically (so `v1.10` > `v1.2`).
         */
        fun pickLatestAgentAsset(entryNames: List<String>): String? =
            entryNames
                .mapNotNull { name ->
                    AGENT_ENTRY_REGEX.matchEntire(name)?.let { m ->
                        name to m.groupValues[1].split(".").map { it.toInt() }
                    }
                }
                .maxWithOrNull(compareBy(VERSION_COMPARATOR) { it.second })
                ?.first

        /**
         * Parse the PyPI JSON-API payload and return the URL of the latest release's wheel.
         *
         * @throws IOException if the payload contains no `bdist_wheel` artifact.
         */
        fun parseWheelUrl(pypiJson: String): String {
            val root = MAPPER.readTree(pypiJson)
            // hmdriver2 is pure-Python and publishes exactly one py3-none-any wheel per
            // release, so firstOrNull reliably returns the single bdist_wheel entry.
            val wheel = root.path("urls").firstOrNull {
                it.path("packagetype").asText() == "bdist_wheel"
            } ?: throw IOException(
                "hmdriver2 release on PyPI has no wheel (bdist_wheel) artifact"
            )
            return wheel.path("url").asText()
        }

        /**
         * Extract the highest-versioned agent asset from [wheelFile] (a `.whl` is a zip).
         *
         * @throws IOException if no `uitest_agent_v*.so` entry is found in the wheel.
         */
        fun extractAgent(wheelFile: File): AgentArtifact {
            ZipFile(wheelFile).use { zip ->
                val names = zip.entries().asSequence().map { it.name }.toList()
                val assetName = pickLatestAgentAsset(names)
                    ?: throw IOException(
                        "no uitest_agent_v*.so found in wheel ${wheelFile.name}"
                    )
                val bytes = zip.getInputStream(zip.getEntry(assetName)).use { it.readBytes() }
                return AgentArtifact(assetName, bytes, sha256Hex(bytes))
            }
        }

        private fun sha256Hex(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString("") { "%02x".format(it) }
    }
}

// ---------------------------------------------------------------------------
// Supporting types
// ---------------------------------------------------------------------------

/**
 * An agent binary extracted from the hmdriver2 wheel, together with its digest.
 *
 * Note: [bytes] is a `ByteArray` — the default `equals`/`hashCode` generated by the
 * Kotlin compiler uses reference equality for arrays, which is acceptable for this
 * data carrier (we never compare two [AgentArtifact] instances by value in production).
 */
data class AgentArtifact(val assetName: String, val bytes: ByteArray, val sha256: String)

/** Downloads a URL's raw bytes. Seam for tests. */
fun interface Downloader {
    fun download(url: String): ByteArray
}

/**
 * Production [Downloader] backed by `java.net.http.HttpClient` with redirect support
 * (PyPI JSON endpoint redirects to `files.pythonhosted.org`).
 */
object HttpDownloader : Downloader {
    private val client: java.net.http.HttpClient = java.net.http.HttpClient.newBuilder()
        .followRedirects(java.net.http.HttpClient.Redirect.NORMAL)
        .connectTimeout(java.time.Duration.ofSeconds(30))
        .build()

    override fun download(url: String): ByteArray {
        val request = java.net.http.HttpRequest.newBuilder(java.net.URI.create(url)).GET().build()
        // Buffers the entire response in memory — fine for the ~150 KB wheel and the small
        // PyPI JSON payload; switch to a streaming body handler if ever used for large artifacts.
        val response = client.send(request, java.net.http.HttpResponse.BodyHandlers.ofByteArray())
        if (response.statusCode() !in 200..299) {
            throw IOException("GET $url failed: HTTP ${response.statusCode()}")
        }
        return response.body()
    }
}
