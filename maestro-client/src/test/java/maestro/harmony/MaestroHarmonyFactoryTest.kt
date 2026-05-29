package maestro.harmony

import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import io.mockk.verify
import maestro.Driver
import maestro.Maestro
import org.junit.jupiter.api.Test

class MaestroHarmonyFactoryTest {

    @Test
    fun `harmony factory calls driver open when openDriver is true`() {
        val mockDriver = mockk<Driver>(relaxed = true)

        Maestro.harmony(mockDriver, openDriver = true)

        verify(exactly = 1) { mockDriver.open() }
    }

    @Test
    fun `harmony factory does not call driver open when openDriver is false`() {
        val mockDriver = mockk<Driver>(relaxed = true)

        Maestro.harmony(mockDriver, openDriver = false)

        verify(exactly = 0) { mockDriver.open() }
    }

    @Test
    fun `harmony factory returns a Maestro instance`() {
        val mockDriver = mockk<Driver>(relaxed = true)

        val maestro = Maestro.harmony(mockDriver, openDriver = false)

        assertThat(maestro).isNotNull()
        assertThat(maestro).isInstanceOf(Maestro::class.java)
    }

    @Test
    fun `harmony factory wires the driver to the returned Maestro instance`() {
        val mockDriver = mockk<Driver>(relaxed = true)

        val maestro = Maestro.harmony(mockDriver, openDriver = false)

        assertThat(maestro.driver).isSameInstanceAs(mockDriver)
    }
}
