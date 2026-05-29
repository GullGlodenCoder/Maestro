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

import maestro.device.Device
import java.io.File
import java.io.IOException

/**
 * Result of running an external process.
 */
data class ProcessResult(val exitCode: Int, val stdout: String, val stderr: String)

/**
 * Functional interface for running an external process — allows injection in tests.
 */
fun interface ProcessRunner {
    fun run(command: List<String>): ProcessResult
}

/**
 * Default implementation using ProcessBuilder; captures stdout and stderr separately.
 *
 * stderr is drained concurrently on a background thread to avoid pipe-buffer deadlock
 * that would occur if the process fills the stderr pipe while the main thread is still
 * blocking on stdout (and vice versa).
 */
object DefaultProcessRunner : ProcessRunner {
    override fun run(command: List<String>): ProcessResult {
        val process = ProcessBuilder(command)
            .redirectErrorStream(false)
            .start()

        var stderr = ""
        val stderrThread = Thread {
            stderr = process.errorStream.bufferedReader().readText()
        }
        stderrThread.start()

        val stdout = process.inputStream.bufferedReader().readText()
        stderrThread.join()
        val exitCode = process.waitFor()
        return ProcessResult(exitCode, stdout, stderr)
    }
}

/**
 * Thin wrapper around `hdc` commands targeting a specific device serial.
 *
 * All methods throw [IOException] on nonzero exit codes, including stderr in the message.
 */
class HdcClient(
    val serial: String,
    private val hdcPath: String = "hdc",
    private val runner: ProcessRunner = DefaultProcessRunner,
) {

    /**
     * Run `hdc -t <serial> shell <command>` and return stdout.
     */
    fun shell(command: String): String =
        exec("-t", serial, "shell", command)

    /**
     * Run `hdc [args]` with this client's serial embedded via [shell]/[exec] helpers.
     * Prefer [shell] for device shell commands. This method is lower-level.
     */
    fun exec(vararg args: String): String {
        val argv = listOf(hdcPath) + args.toList()
        val result = runner.run(argv)
        if (result.exitCode != 0) {
            throw IOException(
                "hdc command failed (exit ${result.exitCode}): ${argv.joinToString(" ")}\n" +
                    "stderr: ${result.stderr.trim()}"
            )
        }
        return result.stdout
    }

    /**
     * Pull a remote file from the device to a local [File].
     * Equivalent to `hdc -t <serial> file recv <remote> <local>`.
     */
    fun fileRecv(remote: String, local: File) {
        exec("-t", serial, "file", "recv", remote, local.absolutePath)
    }

    /**
     * Push a local [File] to a remote path on the device.
     * Equivalent to `hdc -t <serial> file send <local> <remote>`.
     */
    fun fileSend(local: File, remote: String) {
        exec("-t", serial, "file", "send", local.absolutePath, remote)
    }

    /**
     * Forward a local TCP port to a remote TCP port on the device.
     * Equivalent to `hdc -t <serial> fport tcp:<localPort> tcp:<remotePort>`.
     */
    fun forward(localPort: Int, remotePort: Int) {
        exec("-t", serial, "fport", "tcp:$localPort", "tcp:$remotePort")
    }

    /**
     * Remove a previously established port forward.
     * Equivalent to `hdc -t <serial> fport rm tcp:<localPort> tcp:<remotePort>`.
     */
    fun killForward(localPort: Int, remotePort: Int) {
        exec("-t", serial, "fport", "rm", "tcp:$localPort", "tcp:$remotePort")
    }

    companion object {

        private val LOOPBACK_PREFIXES = listOf("127.", "localhost", "::1")

        /**
         * List connected HarmonyOS devices.
         *
         * Parses `hdc list targets -v` output (tab-separated: `serial\tconnType\tstate\thost`).
         * Filters the literal `[Empty]` placeholder line.
         * - USB → [Device.DeviceType.REAL]
         * - TCP + loopback address → [Device.DeviceType.EMULATOR]
         * - TCP + non-loopback → [Device.DeviceType.REAL]
         */
        fun listTargets(
            hdcPath: String = "hdc",
            runner: ProcessRunner = DefaultProcessRunner,
        ): List<Pair<String, Device.DeviceType>> {
            val argv = listOf(hdcPath, "list", "targets", "-v")
            val result = runner.run(argv)
            if (result.exitCode != 0) {
                throw IOException(
                    "hdc list targets failed (exit ${result.exitCode})\nstderr: ${result.stderr.trim()}"
                )
            }
            return result.stdout
                .lines()
                .filter { it.isNotBlank() && !it.contains("[Empty]") }
                .mapNotNull { line ->
                    val parts = line.split("\t")
                    if (parts.isEmpty()) return@mapNotNull null
                    val serial = parts[0].trim()
                    if (serial.isBlank() || serial == "[Empty]") return@mapNotNull null
                    val connType = parts.getOrNull(1)?.trim() ?: "USB"
                    val deviceType = when {
                        connType.equals("USB", ignoreCase = true) -> Device.DeviceType.REAL
                        connType.equals("TCP", ignoreCase = true) -> {
                            // serial for TCP targets is typically host:port or [::1]:port (IPv6)
                            val host = if (serial.startsWith("["))
                                serial.substringAfter("[").substringBefore("]")
                            else
                                serial.substringBefore(":")
                            if (LOOPBACK_PREFIXES.any { host.startsWith(it) || host == it }) {
                                Device.DeviceType.EMULATOR
                            } else {
                                Device.DeviceType.REAL
                            }
                        }
                        else -> Device.DeviceType.REAL
                    }
                    serial to deviceType
                }
        }
    }
}
