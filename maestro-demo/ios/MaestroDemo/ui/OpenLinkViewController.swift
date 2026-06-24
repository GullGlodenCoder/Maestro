import UIKit

/// OpenLink: deep-link landing screen. AppDelegate routes `maestrodemo://<host>`
/// here with the host; the result label reports where the link landed.
class OpenLinkViewController: BaseCapabilityViewController {
    private let host: String?

    init(landedHost: String?) {
        self.host = landedHost
        super.init(title: "OpenLink")
    }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    override func viewDidLoad() {
        super.viewDidLoad()
        let landing = UILabel()
        landing.accessibilityIdentifier = "link__landing"
        landing.numberOfLines = 0
        landing.font = .systemFont(ofSize: 18)
        landing.text = text()
        setContent(topStack([landing]))
        setResult(text())
    }

    private func text() -> String {
        if let host { return "Landed: \(host)" }
        return "Awaiting deep link (maestrodemo://landing)"
    }
}
