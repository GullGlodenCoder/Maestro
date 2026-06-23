import UIKit

/// SwipeRowAction: a single row implemented as a horizontal scroll view whose
/// foreground fills the width and hides a trailing action. Swiping left scrolls
/// the action into view, flipping the result label.
class SwipeRowActionViewController: BaseCapabilityViewController, UIScrollViewDelegate {
    private let scroll = UIScrollView()
    private let hint = "Swipe the row left"

    init() { super.init(title: "SwipeRowAction") }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    override func viewDidLoad() {
        super.viewDidLoad()
        let container = UIView()
        scroll.accessibilityIdentifier = "row__item"
        scroll.delegate = self
        scroll.showsHorizontalScrollIndicator = false
        scroll.translatesAutoresizingMaskIntoConstraints = false
        container.addSubview(scroll)

        let foreground = labeledBox(text: "Swipe me left", bg: .systemGray5, fg: .label)
        let action = labeledBox(text: "Delete", bg: .systemRed, fg: .white)
        let stack = UIStackView(arrangedSubviews: [foreground, action])
        stack.axis = .horizontal
        stack.translatesAutoresizingMaskIntoConstraints = false
        scroll.addSubview(stack)

        let cg = scroll.contentLayoutGuide
        let fg = scroll.frameLayoutGuide
        NSLayoutConstraint.activate([
            scroll.topAnchor.constraint(equalTo: container.topAnchor, constant: 20),
            scroll.leadingAnchor.constraint(equalTo: container.leadingAnchor),
            scroll.trailingAnchor.constraint(equalTo: container.trailingAnchor),
            scroll.heightAnchor.constraint(equalToConstant: 64),

            stack.topAnchor.constraint(equalTo: cg.topAnchor),
            stack.bottomAnchor.constraint(equalTo: cg.bottomAnchor),
            stack.leadingAnchor.constraint(equalTo: cg.leadingAnchor),
            stack.trailingAnchor.constraint(equalTo: cg.trailingAnchor),
            stack.heightAnchor.constraint(equalTo: fg.heightAnchor),

            foreground.widthAnchor.constraint(equalTo: fg.widthAnchor),
            action.widthAnchor.constraint(equalToConstant: 120),
        ])
        setContent(container)
        setResult(hint)
    }

    private func labeledBox(text: String, bg: UIColor, fg: UIColor) -> UIView {
        let box = UIView()
        box.backgroundColor = bg
        let label = UILabel()
        label.text = text
        label.textColor = fg
        label.translatesAutoresizingMaskIntoConstraints = false
        box.addSubview(label)
        NSLayoutConstraint.activate([
            label.centerXAnchor.constraint(equalTo: box.centerXAnchor),
            label.centerYAnchor.constraint(equalTo: box.centerYAnchor),
        ])
        return box
    }

    func scrollViewDidScroll(_ scrollView: UIScrollView) {
        if scrollView.contentOffset.x > 60 { setResult("Action revealed") }
    }

    override func onReset() {
        scroll.setContentOffset(.zero, animated: false)
        setResult(hint)
    }
}
