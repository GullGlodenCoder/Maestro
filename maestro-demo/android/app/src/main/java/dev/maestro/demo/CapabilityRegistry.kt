package dev.maestro.demo

import dev.maestro.demo.ui.TapActivity
import dev.maestro.demo.ui.DoubleTapActivity
import dev.maestro.demo.ui.LongPressActivity
import dev.maestro.demo.ui.SwipeActivity
import dev.maestro.demo.ui.ScrollActivity
import dev.maestro.demo.ui.ScrollUntilVisibleActivity
import dev.maestro.demo.ui.PinchActivity
import dev.maestro.demo.ui.DragAndDropActivity
import dev.maestro.demo.ui.EdgeSwipeActivity
import dev.maestro.demo.ui.PullToRefreshActivity
import dev.maestro.demo.ui.SwipeRowActionActivity
import dev.maestro.demo.ui.InputActivity
import dev.maestro.demo.ui.PressKeyActivity
import dev.maestro.demo.ui.BackActivity
import dev.maestro.demo.ui.LifecycleActivity
import dev.maestro.demo.ui.OpenLinkActivity
import dev.maestro.demo.ui.AssertVisibleActivity
import dev.maestro.demo.ui.WaitActivity
import dev.maestro.demo.ui.DeviceStatusActivity

object CapabilityRegistry {
    val all: List<Capability> = listOf(
        Capability("tap", "Tap", "Touch", TapActivity::class.java),
        Capability("doubletap", "DoubleTap", "Touch", DoubleTapActivity::class.java),
        Capability("longpress", "LongPress", "Touch", LongPressActivity::class.java),
        Capability("swipe", "Swipe", "Gesture", SwipeActivity::class.java),
        Capability("scroll", "Scroll", "Gesture", ScrollActivity::class.java),
        Capability("scrolluntilvisible", "ScrollUntilVisible", "Gesture", ScrollUntilVisibleActivity::class.java),
        Capability("pinch", "Pinch", "Gesture", PinchActivity::class.java),
        Capability("draganddrop", "DragAndDrop", "Gesture", DragAndDropActivity::class.java),
        Capability("edgeswipe", "EdgeSwipe", "Gesture", EdgeSwipeActivity::class.java),
        Capability("pulltorefresh", "PullToRefresh", "List", PullToRefreshActivity::class.java),
        Capability("swiperowaction", "SwipeRowAction", "List", SwipeRowActionActivity::class.java),
        Capability("input", "Input", "Input", InputActivity::class.java),
        Capability("presskey", "PressKey", "Keys", PressKeyActivity::class.java),
        Capability("back", "Back", "Nav", BackActivity::class.java),
        Capability("lifecycle", "AppLifecycle", "Nav", LifecycleActivity::class.java),
        Capability("openlink", "OpenLink", "Nav", OpenLinkActivity::class.java),
        Capability("assertvisible", "AssertVisible", "Assert", AssertVisibleActivity::class.java),
        Capability("wait", "Wait", "Assert", WaitActivity::class.java),
        Capability("device", "Device", "System", DeviceStatusActivity::class.java),
    )
}
