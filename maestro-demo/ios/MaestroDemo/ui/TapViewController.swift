import UIKit

/// Tap: a button that increments a counter shown in the result label.
class TapViewController: BaseCapabilityViewController {
    private var count = 0

    init() { super.init(title: "Tap") }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    override func viewDidLoad() {
        super.viewDidLoad()
        let button = UIButton(type: .system)
        button.accessibilityIdentifier = "tap__button"
        button.setTitle("Tap me", for: .normal)
        button.titleLabel?.font = .systemFont(ofSize: 20)
        button.addTarget(self, action: #selector(handleTap), for: .touchUpInside)
        button.translatesAutoresizingMaskIntoConstraints = false

        let container = UIView()
        container.addSubview(button)
        NSLayoutConstraint.activate([
            button.topAnchor.constraint(equalTo: container.topAnchor, constant: 8),
            button.leadingAnchor.constraint(equalTo: container.leadingAnchor),
        ])
        setContent(container)
        setResult("Tapped: 0")
    }

    @objc private func handleTap() { count += 1; setResult("Tapped: \(count)") }
    override func onReset() { count = 0; setResult("Tapped: 0") }
}
