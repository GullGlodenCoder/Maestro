import UIKit

/// LongPress: a press area that reports when a long-press gesture begins.
class LongPressViewController: BaseCapabilityViewController {
    init() { super.init(title: "LongPress") }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    override func viewDidLoad() {
        super.viewDidLoad()
        let area = makeArea(id: "lp__area", hint: "Long-press here")
        area.addGestureRecognizer(UILongPressGestureRecognizer(target: self, action: #selector(handleLongPress)))
        setContent(area)
        setResult("Idle")
    }

    @objc private func handleLongPress(_ gr: UILongPressGestureRecognizer) {
        if gr.state == .began { setResult("Long-pressed") }
    }

    override func onReset() { setResult("Idle") }
}
