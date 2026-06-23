import UIKit

/// Reusable gesture-trail canvas: accumulates touch points into a stroke and,
/// on lift, colours it by dominant direction (UP=green, DOWN=blue, LEFT=orange,
/// RIGHT=purple) and reports the direction. Reused by Swipe and EdgeSwipe.
class TrailCanvasView: UIView {
    private struct Stroke { let path: UIBezierPath; let color: UIColor }
    private var strokes: [Stroke] = []
    private var current: UIBezierPath?
    private var startPoint: CGPoint = .zero

    /// Called on touch-up with the chosen colour and direction string.
    var onStroke: ((UIColor, String) -> Void)?

    override init(frame: CGRect) { super.init(frame: frame); commonInit() }
    required init?(coder: NSCoder) { super.init(coder: coder); commonInit() }
    private func commonInit() {
        backgroundColor = .systemGray6
        isMultipleTouchEnabled = false
    }

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let t = touches.first else { return }
        startPoint = t.location(in: self)
        let path = UIBezierPath()
        path.lineWidth = 5
        path.lineCapStyle = .round
        path.move(to: startPoint)
        current = path
        setNeedsDisplay()
    }

    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let t = touches.first, let path = current else { return }
        path.addLine(to: t.location(in: self))
        setNeedsDisplay()
    }

    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let t = touches.first, let path = current else { return }
        let end = t.location(in: self)
        let dx = end.x - startPoint.x, dy = end.y - startPoint.y
        let dir = abs(dx) > abs(dy) ? (dx > 0 ? "RIGHT" : "LEFT") : (dy > 0 ? "DOWN" : "UP")
        let color: UIColor
        switch dir {
        case "UP": color = .systemGreen
        case "DOWN": color = .systemBlue
        case "LEFT": color = .systemOrange
        default: color = .systemPurple
        }
        strokes.append(Stroke(path: path, color: color))
        current = nil
        setNeedsDisplay()
        onStroke?(color, dir)
    }

    override func draw(_ rect: CGRect) {
        for s in strokes { s.color.setStroke(); s.path.stroke() }
        if let c = current { UIColor.gray.setStroke(); c.stroke() }
    }

    func clear() { strokes.removeAll(); current = nil; setNeedsDisplay() }
}
