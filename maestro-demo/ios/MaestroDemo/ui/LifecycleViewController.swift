import UIKit

/// AppLifecycle: shows a launch counter persisted in UserDefaults and bumped on
/// every cold launch (see AppDelegate). `launchApp: { clearState: true }` wipes
/// the container, so the counter resets — proving state clearing.
class LifecycleViewController: BaseCapabilityViewController {
    static let launchCountKey = "launchCount"

    init() { super.init(title: "AppLifecycle") }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    override func viewDidLoad() {
        super.viewDidLoad()
        let counter = UILabel()
        counter.accessibilityIdentifier = "life__counter"
        counter.font = .systemFont(ofSize: 18)
        counter.text = launchText()
        setContent(topStack([counter]))
        setResult(launchText())
    }

    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        setResult(launchText())
    }

    private func launchText() -> String {
        "Launches: \(UserDefaults.standard.integer(forKey: Self.launchCountKey))"
    }
}
