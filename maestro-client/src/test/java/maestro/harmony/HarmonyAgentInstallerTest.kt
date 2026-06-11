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

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class HarmonyAgentInstallerTest {

    // -------------------------------------------------------------------------
    // A1: Agent asset version selection
    // -------------------------------------------------------------------------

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

    // -------------------------------------------------------------------------
    // A2: PyPI wheel-URL parsing
    // -------------------------------------------------------------------------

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

    // -------------------------------------------------------------------------
    // A3: Wheel (zip) entry listing + extraction
    // -------------------------------------------------------------------------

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

    // -------------------------------------------------------------------------
    // A4: Installer orchestration
    // -------------------------------------------------------------------------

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
        val psOutput = "shell         55173      1 0 08:13:58 ?     00:00:00 uitest start-daemon singleness\n" +
            "shell         60001      1 0 09:00:00 ?     00:00:00 some-other-proc\n"
        val runner = RecordingRunner(mapOf("ps -ef" to ProcessResult(0, psOutput, "")))
        var verified = false
        val installer = HarmonyAgentInstaller(
            HdcClient("SERIAL", runner = runner),
            daemonVerifier = {
                // Ordering contract: kill -9 must be issued BEFORE verification,
                // otherwise the old agent stays loaded in the running daemon.
                assertThat(runner.commands.map { it.joinToString(" ") }
                    .any { it.contains("shell") && it.contains("kill -9 55173") }).isTrue()
                verified = true
            },
        )
        installer.restartDaemonAndVerify()
        val joined = runner.commands.map { it.joinToString(" ") }
        assertThat(joined.any { it.contains("shell") && it.contains("kill -9 55173") }).isTrue()
        assertThat(joined.none { it.contains("kill -9 60001") }).isTrue()
        assertThat(verified).isTrue()
    }

    @Test
    fun `killStaleDaemons is best-effort when ps fails`() {
        val runner = RecordingRunner(mapOf("ps -ef" to ProcessResult(1, "", "ps: not found")))
        var verified = false
        val installer = HarmonyAgentInstaller(
            HdcClient("SERIAL", runner = runner),
            daemonVerifier = { verified = true },
        )
        installer.restartDaemonAndVerify()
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
}
