import UIKit

/// One Maestro-testable capability: a home-list entry that builds its own screen.
/// `key` drives the cross-platform element-id convention `<key>__<role>`.
struct Capability {
    let key: String
    let title: String
    let category: String
    let make: () -> UIViewController
}
