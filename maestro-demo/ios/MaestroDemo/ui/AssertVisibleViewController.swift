import UIKit

/// AssertVisible: a toggle flips a target label between hidden and visible,
/// exercising assertNotVisible / assertVisible.
class AssertVisibleViewController: BaseCapabilityViewController {
    private let target = UILabel()

    init() { super.init(title: "AssertVisible") }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    override func viewDidLoad() {
        super.viewDidLoad()
        let toggle = UIButton(type: .system)
        toggle.accessibilityIdentifier = "vis__toggle"
        toggle.setTitle("Toggle target", for: .normal)
        toggle.titleLabel?.font = .systemFont(ofSize: 20)
        toggle.addTarget(self, action: #selector(toggleTarget), for: .touchUpInside)

        target.accessibilityIdentifier = "vis__target"
        target.text = "Now you see me"
        target.font = .systemFont(ofSize: 18)
        target.isHidden = true

        setContent(topStack([toggle, target]))
        setResult("Target hidden")
    }

    @objc private func toggleTarget() {
        target.isHidden.toggle()
        setResult(target.isHidden ? "Target hidden" : "Target visible")
    }

    override func onReset() {
        target.isHidden = true
        setResult("Target hidden")
    }
}
