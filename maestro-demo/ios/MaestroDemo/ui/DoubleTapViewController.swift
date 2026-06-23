import UIKit

/// DoubleTap: a tap area that counts double-tap gestures.
class DoubleTapViewController: BaseCapabilityViewController {
    private var n = 0

    init() { super.init(title: "DoubleTap") }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    override func viewDidLoad() {
        super.viewDidLoad()
        let area = makeArea(id: "dtap__area", hint: "Double-tap here")
        let gr = UITapGestureRecognizer(target: self, action: #selector(handleDoubleTap))
        gr.numberOfTapsRequired = 2
        area.addGestureRecognizer(gr)
        setContent(area)
        setResult("Double-tapped: 0")
    }

    @objc private func handleDoubleTap() { n += 1; setResult("Double-tapped: \(n)") }
    override func onReset() { n = 0; setResult("Double-tapped: 0") }
}
