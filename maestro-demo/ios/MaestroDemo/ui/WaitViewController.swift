import UIKit

/// Wait: tapping start reveals a "done" label after a 2s delay, exercising
/// extendedWaitUntil.
class WaitViewController: BaseCapabilityViewController {
    private let done = UILabel()

    init() { super.init(title: "Wait") }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    override func viewDidLoad() {
        super.viewDidLoad()
        let start = UIButton(type: .system)
        start.accessibilityIdentifier = "wait__start"
        start.setTitle("Start (2s)", for: .normal)
        start.titleLabel?.font = .systemFont(ofSize: 20)
        start.addTarget(self, action: #selector(startWait), for: .touchUpInside)

        done.accessibilityIdentifier = "wait__done"
        done.text = "Done!"
        done.font = .systemFont(ofSize: 18)
        done.isHidden = true

        setContent(topStack([start, done]))
        setResult("Idle")
    }

    @objc private func startWait() {
        done.isHidden = true
        setResult("Waiting...")
        DispatchQueue.main.asyncAfter(deadline: .now() + 2) { [weak self] in
            self?.done.isHidden = false
            self?.setResult("Done")
        }
    }

    override func onReset() {
        done.isHidden = true
        setResult("Idle")
    }
}
