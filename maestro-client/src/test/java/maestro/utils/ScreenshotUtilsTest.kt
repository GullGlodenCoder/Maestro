package maestro.utils

import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import maestro.DeviceInfo
import maestro.Driver
import maestro.TreeNode
import maestro.device.Platform
import org.junit.jupiter.api.Test
import kotlin.system.measureTimeMillis

internal class ScreenshotUtilsTest {

    /** A driver whose view hierarchy changes on every fetch (a screen that re-renders continuously). */
    private fun neverIdleDriver(fetchCostMs: Long, onFetch: (Int) -> Unit): Driver {
        val driver = mockk<Driver>()
        var fetches = 0
        every { driver.deviceInfo() } returns DeviceInfo(
            platform = Platform.ANDROID,
            widthPixels = 1080,
            heightPixels = 2240,
            widthGrid = 1080,
            heightGrid = 2240,
        )
        every { driver.contentDescriptor(any()) } answers {
            fetches++
            onFetch(fetches)
            Thread.sleep(fetchCostMs)
            TreeNode(attributes = mutableMapOf("tick" to fetches.toString()))
        }
        return driver
    }

    /** A driver whose hierarchy stabilizes immediately (normal screen). */
    private fun settledDriver(onFetch: (Int) -> Unit): Driver {
        val driver = mockk<Driver>()
        var fetches = 0
        every { driver.deviceInfo() } returns DeviceInfo(
            platform = Platform.ANDROID,
            widthPixels = 1080,
            heightPixels = 2240,
            widthGrid = 1080,
            heightGrid = 2240,
        )
        every { driver.contentDescriptor(any()) } answers {
            fetches++
            onFetch(fetches)
            TreeNode(attributes = mutableMapOf("static" to "true"))
        }
        return driver
    }

    @Test
    internal fun `default settle wait is wall-clock bounded on never-idle screens`() {
        // A continuously re-rendering screen (e.g. a list ticking every 250ms) where each
        // hierarchy fetch is slow: the default (timeoutMs = null) settle wait used to run
        // 1 + 10 fetches regardless of elapsed time (≈ 7.5s here, minutes on slow devices).
        var fetches = 0
        val driver = neverIdleDriver(fetchCostMs = 500) { fetches = it }

        val elapsed = measureTimeMillis {
            ScreenshotUtils.waitForAppToSettle(initialHierarchy = null, driver = driver, timeoutMs = null)
        }

        // Must stay within the default wall-clock budget plus at most one in-flight fetch
        // (generous ceiling to absorb mockk first-call warmup; pre-fix behaviour was ≈7.5s).
        assertThat(elapsed).isLessThan(5_500)
        assertThat(fetches).isAtMost(8)
    }

    @Test
    internal fun `default settle wait returns as soon as the hierarchy stabilizes`() {
        var fetches = 0
        val driver = settledDriver { fetches = it }

        val elapsed = measureTimeMillis {
            ScreenshotUtils.waitForAppToSettle(initialHierarchy = null, driver = driver, timeoutMs = null)
        }

        // initial fetch + one confirming fetch, no timeout burned
        assertThat(fetches).isAtMost(3)
        assertThat(elapsed).isLessThan(1_500)
    }
}
