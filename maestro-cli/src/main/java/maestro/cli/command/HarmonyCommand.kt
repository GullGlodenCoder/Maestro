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
        // No default action — print usage with the subcommand list.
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
    var disableANSIMixin: DisableAnsiMixin? = null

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
