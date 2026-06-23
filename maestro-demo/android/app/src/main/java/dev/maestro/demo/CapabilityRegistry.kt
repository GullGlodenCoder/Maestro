package dev.maestro.demo
import dev.maestro.demo.ui.TapActivity
import dev.maestro.demo.ui.DoubleTapActivity
import dev.maestro.demo.ui.LongPressActivity
object CapabilityRegistry {
    val all: List<Capability> = listOf(
        Capability("tap", "Tap", "Touch", TapActivity::class.java),
        Capability("doubletap", "DoubleTap", "Touch", DoubleTapActivity::class.java),
        Capability("longpress", "LongPress", "Touch", LongPressActivity::class.java),
    )
}
