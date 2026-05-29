package maestro.harmony

import com.google.common.truth.Truth.assertThat
import maestro.device.Device
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.File
import java.io.IOException

class HdcClientTest {

    // -------------------------------------------------------------------------
    // Helper that records the argv passed to it and returns a configurable result
    // -------------------------------------------------------------------------
    private data class Invocation(val command: List<String>)

    private fun fakeRunner(
        exitCode: Int = 0,
        stdout: String = "",
        stderr: String = "",
        capture: MutableList<Invocation>? = null,
    ): ProcessRunner = ProcessRunner { command ->
        capture?.add(Invocation(command))
        ProcessResult(exitCode, stdout, stderr)
    }

    // -------------------------------------------------------------------------
    // shell()
    // -------------------------------------------------------------------------

    @Test
    fun `shell emits hdc -t serial shell command`() {
        val captured = mutableListOf<Invocation>()
        val client = HdcClient("ABC123", runner = fakeRunner(capture = captured))

        client.shell("uitest dumpLayout -p /data/local/tmp/h.json")

        assertThat(captured).hasSize(1)
        assertThat(captured[0].command).containsExactly(
            "hdc", "-t", "ABC123", "shell", "uitest dumpLayout -p /data/local/tmp/h.json"
        ).inOrder()
    }

    @Test
    fun `shell throws IOException on nonzero exit code`() {
        val client = HdcClient("ABC123", runner = fakeRunner(exitCode = 1, stderr = "some error"))

        val ex = assertThrows<IOException> { client.shell("any command") }
        assertThat(ex.message).contains("some error")
    }

    // -------------------------------------------------------------------------
    // exec()
    // -------------------------------------------------------------------------

    @Test
    fun `exec builds argv correctly`() {
        val captured = mutableListOf<Invocation>()
        val client = HdcClient("DEV1", hdcPath = "/usr/local/bin/hdc", runner = fakeRunner(capture = captured))

        client.exec("-t", "DEV1", "version")

        assertThat(captured[0].command).containsExactly(
            "/usr/local/bin/hdc", "-t", "DEV1", "version"
        ).inOrder()
    }

    // -------------------------------------------------------------------------
    // fileRecv()
    // -------------------------------------------------------------------------

    @Test
    fun `fileRecv emits hdc -t serial file recv remote local`() {
        val captured = mutableListOf<Invocation>()
        val client = HdcClient("DEV2", runner = fakeRunner(capture = captured))
        val local = File("/tmp/h.json")

        client.fileRecv("/data/local/tmp/h.json", local)

        assertThat(captured[0].command).containsExactly(
            "hdc", "-t", "DEV2", "file", "recv", "/data/local/tmp/h.json", local.absolutePath
        ).inOrder()
    }

    // -------------------------------------------------------------------------
    // fileSend()
    // -------------------------------------------------------------------------

    @Test
    fun `fileSend emits hdc -t serial file send local remote`() {
        val captured = mutableListOf<Invocation>()
        val client = HdcClient("DEV3", runner = fakeRunner(capture = captured))
        val local = File("/tmp/agent.so")

        client.fileSend(local, "/data/local/tmp/agent.so")

        assertThat(captured[0].command).containsExactly(
            "hdc", "-t", "DEV3", "file", "send", local.absolutePath, "/data/local/tmp/agent.so"
        ).inOrder()
    }

    // -------------------------------------------------------------------------
    // forward()
    // -------------------------------------------------------------------------

    @Test
    fun `forward emits hdc -t serial fport tcp-local tcp-remote`() {
        val captured = mutableListOf<Invocation>()
        val client = HdcClient("DEV4", runner = fakeRunner(capture = captured))

        client.forward(8012, 8012)

        assertThat(captured[0].command).containsExactly(
            "hdc", "-t", "DEV4", "fport", "tcp:8012", "tcp:8012"
        ).inOrder()
    }

    // -------------------------------------------------------------------------
    // killForward()
    // -------------------------------------------------------------------------

    @Test
    fun `killForward emits hdc -t serial fport rm tcp-local tcp-remote`() {
        val captured = mutableListOf<Invocation>()
        val client = HdcClient("DEV5", runner = fakeRunner(capture = captured))

        client.killForward(8012, 8012)

        assertThat(captured[0].command).containsExactly(
            "hdc", "-t", "DEV5", "fport", "rm", "tcp:8012", "tcp:8012"
        ).inOrder()
    }

    // -------------------------------------------------------------------------
    // listTargets()
    // -------------------------------------------------------------------------

    @Test
    fun `listTargets filters Empty placeholder`() {
        val runner = fakeRunner(stdout = "[Empty]\n")
        val result = HdcClient.listTargets(runner = runner)
        assertThat(result).isEmpty()
    }

    @Test
    fun `listTargets parses USB device as REAL`() {
        val runner = fakeRunner(stdout = "ABC123\tUSB\tConnected\t\n")
        val result = HdcClient.listTargets(runner = runner)
        assertThat(result).hasSize(1)
        assertThat(result[0].first).isEqualTo("ABC123")
        assertThat(result[0].second).isEqualTo(Device.DeviceType.REAL)
    }

    @Test
    fun `listTargets parses TCP loopback device as EMULATOR`() {
        val runner = fakeRunner(stdout = "127.0.0.1:5555\tTCP\tConnected\t\n")
        val result = HdcClient.listTargets(runner = runner)
        assertThat(result).hasSize(1)
        assertThat(result[0].first).isEqualTo("127.0.0.1:5555")
        assertThat(result[0].second).isEqualTo(Device.DeviceType.EMULATOR)
    }

    @Test
    fun `listTargets parses TCP localhost device as EMULATOR`() {
        val runner = fakeRunner(stdout = "localhost:5555\tTCP\tConnected\t\n")
        val result = HdcClient.listTargets(runner = runner)
        assertThat(result).hasSize(1)
        assertThat(result[0].first).isEqualTo("localhost:5555")
        assertThat(result[0].second).isEqualTo(Device.DeviceType.EMULATOR)
    }

    @Test
    fun `listTargets parses TCP IPv6 loopback device as EMULATOR`() {
        val runner = fakeRunner(stdout = "[::1]:5555\tTCP\tConnected\t\n")
        val result = HdcClient.listTargets(runner = runner)
        assertThat(result).hasSize(1)
        assertThat(result[0].first).isEqualTo("[::1]:5555")
        assertThat(result[0].second).isEqualTo(Device.DeviceType.EMULATOR)
    }

    @Test
    fun `listTargets parses TCP non-loopback device as REAL`() {
        val runner = fakeRunner(stdout = "192.168.1.100:5555\tTCP\tConnected\t\n")
        val result = HdcClient.listTargets(runner = runner)
        assertThat(result).hasSize(1)
        assertThat(result[0].first).isEqualTo("192.168.1.100:5555")
        assertThat(result[0].second).isEqualTo(Device.DeviceType.REAL)
    }

    @Test
    fun `listTargets parses multiple targets`() {
        val runner = fakeRunner(
            stdout = "USB_DEV\tUSB\tConnected\t\n127.0.0.1:5555\tTCP\tConnected\t\n"
        )
        val result = HdcClient.listTargets(runner = runner)
        assertThat(result).hasSize(2)
        assertThat(result[0].second).isEqualTo(Device.DeviceType.REAL)
        assertThat(result[1].second).isEqualTo(Device.DeviceType.EMULATOR)
    }

    @Test
    fun `listTargets emits hdc list targets -v`() {
        val captured = mutableListOf<Invocation>()
        val runner = ProcessRunner { command ->
            captured.add(Invocation(command))
            ProcessResult(0, "", "")
        }

        HdcClient.listTargets(hdcPath = "hdc", runner = runner)

        assertThat(captured).hasSize(1)
        assertThat(captured[0].command).containsExactly("hdc", "list", "targets", "-v").inOrder()
    }

    @Test
    fun `listTargets throws IOException on nonzero exit`() {
        val runner = fakeRunner(exitCode = 1, stderr = "hdc not found")
        val ex = assertThrows<IOException> { HdcClient.listTargets(runner = runner) }
        assertThat(ex.message).contains("hdc not found")
    }
}
