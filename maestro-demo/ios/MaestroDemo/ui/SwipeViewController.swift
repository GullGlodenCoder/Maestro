import UIKit

/// Swipe: a trail canvas that reports the dominant swipe direction.
class SwipeViewController: BaseCapabilityViewController {
    private let canvas = TrailCanvasView()

    init() { super.init(title: "Swipe") }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    override func viewDidLoad() {
        super.viewDidLoad()
        canvas.accessibilityIdentifier = "swipe__canvas"
        canvas.onStroke = { [weak self] _, dir in self?.setResult("Swipe: \(dir)") }
        setContent(canvas)
        setResult("Swipe: \u{2014}")
    }

    override func onReset() { canvas.clear(); setResult("Swipe: \u{2014}") }
}
