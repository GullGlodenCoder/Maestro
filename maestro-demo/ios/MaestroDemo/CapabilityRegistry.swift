import UIKit

/// Single source of truth for the capability list shown on the home screen.
/// Later tasks append entries here (one per capability screen).
enum CapabilityRegistry {
    static let all: [Capability] = [
        Capability(key: "tap", title: "Tap", category: "Touch", make: { TapViewController() }),
        Capability(key: "doubletap", title: "DoubleTap", category: "Touch", make: { DoubleTapViewController() }),
        Capability(key: "longpress", title: "LongPress", category: "Touch", make: { LongPressViewController() }),
        Capability(key: "swipe", title: "Swipe", category: "Gesture", make: { SwipeViewController() }),
        Capability(key: "scroll", title: "Scroll", category: "Gesture", make: { ScrollViewController() }),
        Capability(key: "scrollUntilVisible", title: "ScrollUntilVisible", category: "Gesture", make: { ScrollUntilVisibleViewController() }),
        Capability(key: "pinch", title: "Pinch", category: "Gesture", make: { PinchViewController() }),
        Capability(key: "dragAndDrop", title: "DragAndDrop", category: "Gesture", make: { DragAndDropViewController() }),
        Capability(key: "edgeSwipe", title: "EdgeSwipe", category: "Gesture", make: { EdgeSwipeViewController() }),
        Capability(key: "pullToRefresh", title: "PullToRefresh", category: "List", make: { PullToRefreshViewController() }),
        Capability(key: "swipeRowAction", title: "SwipeRowAction", category: "List", make: { SwipeRowActionViewController() }),
        Capability(key: "input", title: "Input", category: "Input", make: { InputViewController() }),
        Capability(key: "pressKey", title: "PressKey", category: "Navigation", make: { PressKeyViewController() }),
        Capability(key: "back", title: "Back", category: "Navigation", make: { BackViewController() }),
        Capability(key: "appLifecycle", title: "AppLifecycle", category: "Navigation", make: { LifecycleViewController() }),
        Capability(key: "openLink", title: "OpenLink", category: "Navigation", make: { OpenLinkViewController(landedHost: nil) }),
        Capability(key: "assertVisible", title: "AssertVisible", category: "Assert", make: { AssertVisibleViewController() }),
        Capability(key: "wait", title: "Wait", category: "Assert", make: { WaitViewController() }),
        Capability(key: "deviceStatus", title: "Device", category: "Device", make: { DeviceStatusViewController() }),
    ]
}
