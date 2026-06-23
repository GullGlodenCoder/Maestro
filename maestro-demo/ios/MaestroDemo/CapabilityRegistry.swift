import UIKit

/// Single source of truth for the capability list shown on the home screen.
/// Later tasks append entries here (one per capability screen).
enum CapabilityRegistry {
    static let all: [Capability] = [
        Capability(key: "tap", title: "Tap", category: "Touch", make: { TapViewController() }),
    ]
}
