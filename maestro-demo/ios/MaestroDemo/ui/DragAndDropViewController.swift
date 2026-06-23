import UIKit

/// DragAndDrop: drag the red source onto the gray target; a hit turns it green.
class DragAndDropViewController: BaseCapabilityViewController {
    private let source = UIView()
    private let target = UIView()
    private var startCenter: CGPoint = .zero
    private let hint = "Drag red onto gray"

    init() { super.init(title: "DragAndDrop") }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    override func viewDidLoad() {
        super.viewDidLoad()
        let container = UIView()
        target.accessibilityIdentifier = "drag__target"
        target.backgroundColor = .systemGray4
        target.layer.cornerRadius = 8
        source.accessibilityIdentifier = "drag__source"
        source.backgroundColor = .systemRed
        source.layer.cornerRadius = 8
        for v in [target, source] {
            v.translatesAutoresizingMaskIntoConstraints = false
            container.addSubview(v)
        }
        NSLayoutConstraint.activate([
            source.topAnchor.constraint(equalTo: container.topAnchor, constant: 20),
            source.centerXAnchor.constraint(equalTo: container.centerXAnchor),
            source.widthAnchor.constraint(equalToConstant: 100),
            source.heightAnchor.constraint(equalToConstant: 100),
            target.bottomAnchor.constraint(equalTo: container.bottomAnchor, constant: -20),
            target.centerXAnchor.constraint(equalTo: container.centerXAnchor),
            target.widthAnchor.constraint(equalToConstant: 160),
            target.heightAnchor.constraint(equalToConstant: 160),
        ])
        source.addGestureRecognizer(UIPanGestureRecognizer(target: self, action: #selector(handlePan)))
        setContent(container)
        setResult(hint)
    }

    @objc private func handlePan(_ gr: UIPanGestureRecognizer) {
        guard let container = source.superview else { return }
        switch gr.state {
        case .began:
            startCenter = source.center
        case .changed:
            let t = gr.translation(in: container)
            source.center = CGPoint(x: startCenter.x + t.x, y: startCenter.y + t.y)
        case .ended, .cancelled:
            if target.frame.contains(source.center) {
                target.backgroundColor = .systemGreen
                setResult("Dropped")
            } else {
                source.center = startCenter
            }
        default:
            break
        }
    }

    override func onReset() {
        target.backgroundColor = .systemGray4
        view.setNeedsLayout()
        view.layoutIfNeeded()
        setResult(hint)
    }
}
