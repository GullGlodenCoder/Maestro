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
    ]
}
