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
}
