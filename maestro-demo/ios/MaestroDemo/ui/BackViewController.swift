import UIKit

/// Back: demonstrates the nav back-stack. iOS has no hardware back and Maestro's
/// `back` command is a no-op on iOS, so the back-stack is exercised with explicit
/// push ("Go deeper") / pop ("Go back") and a depth label.
class BackViewController: BaseCapabilityViewController {
    init() { super.init(title: "Back") }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    override func viewDidLoad() {
        super.viewDidLoad()
        let deeper = UIButton(type: .system)
        deeper.accessibilityIdentifier = "nav__deeper"
        deeper.setTitle("Go deeper", for: .normal)
        deeper.titleLabel?.font = .systemFont(ofSize: 20)
        deeper.addTarget(self, action: #selector(goDeeper), for: .touchUpInside)
        setContent(topStack([deeper]))
        setResult("Depth: 1")
    }

    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        setResult("Depth: 1")
    }

    @objc private func goDeeper() {
        navigationController?.pushViewController(BackChildViewController(), animated: true)
    }
}

/// Second-level screen pushed by BackViewController; pops back via "Go back".
class BackChildViewController: BaseCapabilityViewController {
    init() { super.init(title: "BackChild") }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    override func viewDidLoad() {
        super.viewDidLoad()
        let back = UIButton(type: .system)
        back.accessibilityIdentifier = "nav__back"
        back.setTitle("Go back", for: .normal)
        back.titleLabel?.font = .systemFont(ofSize: 20)
        back.addTarget(self, action: #selector(goBack), for: .touchUpInside)
        setContent(topStack([back]))
        setResult("Depth: 2")
    }

    @objc private func goBack() {
        navigationController?.popViewController(animated: true)
    }
}
