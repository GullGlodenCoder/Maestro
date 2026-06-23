import UIKit

/// Pinch: a box scaled by a pinch gesture; result reports the accumulated scale.
class PinchViewController: BaseCapabilityViewController {
    private var scale: CGFloat = 1
    private let box = UIView()

    init() { super.init(title: "Pinch") }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    override func viewDidLoad() {
        super.viewDidLoad()
        let container = UIView()
        box.accessibilityIdentifier = "pinch__box"
        box.backgroundColor = .systemBlue
        box.layer.cornerRadius = 8
        box.translatesAutoresizingMaskIntoConstraints = false
        container.addSubview(box)
        NSLayoutConstraint.activate([
            box.centerXAnchor.constraint(equalTo: container.centerXAnchor),
            box.centerYAnchor.constraint(equalTo: container.centerYAnchor),
            box.widthAnchor.constraint(equalToConstant: 120),
            box.heightAnchor.constraint(equalToConstant: 120),
        ])
        container.addGestureRecognizer(UIPinchGestureRecognizer(target: self, action: #selector(handlePinch)))
        setContent(container)
        setResult("Scale: 1.00x")
    }

    @objc private func handlePinch(_ gr: UIPinchGestureRecognizer) {
        guard gr.state == .changed || gr.state == .ended else { return }
        scale = min(max(scale * gr.scale, 0.5), 4)
        gr.scale = 1
        box.transform = CGAffineTransform(scaleX: scale, y: scale)
        setResult(String(format: "Pinched (scale %.2fx)", scale))
    }

    override func onReset() {
        scale = 1
        box.transform = .identity
        setResult("Scale: 1.00x")
    }
}
