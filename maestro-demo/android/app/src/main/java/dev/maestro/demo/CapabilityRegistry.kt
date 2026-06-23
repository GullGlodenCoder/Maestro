package dev.maestro.demo
import dev.maestro.demo.ui.TapActivity
object CapabilityRegistry {
    val all: List<Capability> = listOf(
        Capability("tap", "Tap", "Touch", TapActivity::class.java),
    )
}
