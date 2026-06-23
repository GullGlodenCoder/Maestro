import UIKit

/// EdgeSwipe: a pan on the full-screen root view reports which screen edge a
/// swipe started from. The nav pop gesture is disabled here so a LEFT edge
/// swipe is observable instead of popping back to home.
class EdgeSwipeViewController: BaseCapabilityViewController {
    init() { super.init(title: "EdgeSwipe") }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    override func viewDidLoad() {
        super.viewDidLoad()
        setContent(makeArea(id: "edge__canvas", hint: "Swipe in from a screen edge"))
        setResult("Edge: \u{2014}")
        view.addGestureRecognizer(UIPanGestureRecognizer(target: self, action: #selector(handlePan)))
    }

    @objc private func handlePan(_ gr: UIPanGestureRecognizer) {
        guard gr.state == .began else { return }
        let p = gr.location(in: view)
        let b = view.bounds
        let margin: CGFloat = 40
        let edge: String?
        if p.x <= margin { edge = "LEFT" }
        else if p.x >= b.width - margin { edge = "RIGHT" }
        else if p.y <= margin { edge = "TOP" }
        else if p.y >= b.height - margin { edge = "BOTTOM" }
        else { edge = nil }
        if let edge { setResult("Edge: \(edge)") }
    }

    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        navigationController?.interactivePopGestureRecognizer?.isEnabled = false
    }

    override func viewWillDisappear(_ animated: Bool) {
        super.viewWillDisappear(animated)
        navigationController?.interactivePopGestureRecognizer?.isEnabled = true
    }

    override func onReset() { setResult("Edge: \u{2014}") }
}
