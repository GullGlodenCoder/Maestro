import UIKit

/// Shared chrome for every capability screen: title + flexible content slot +
/// a result label (`result__text`, the flow assertion point) + a Reset button
/// (`reset__button`). Subclasses fill `contentView` via `setContent(_:)`,
/// report outcomes via `setResult(_:)`, and override `onReset()`.
class BaseCapabilityViewController: UIViewController {
    private let titleLabel = UILabel()
    let contentView = UIView()
    private let resultLabel = UILabel()
    private let resetButton = UIButton(type: .system)

    init(title: String) {
        super.init(nibName: nil, bundle: nil)
        self.title = title
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .systemBackground

        titleLabel.accessibilityIdentifier = "title__text"
        titleLabel.font = .boldSystemFont(ofSize: 20)
        titleLabel.text = title

        contentView.setContentHuggingPriority(.defaultLow, for: .vertical)

        resultLabel.accessibilityIdentifier = "result__text"
        resultLabel.font = .systemFont(ofSize: 16)
        resultLabel.textColor = UIColor(red: 0, green: 0.4, blue: 0.8, alpha: 1)
        resultLabel.numberOfLines = 0
        resultLabel.text = "\u{2014}"

        resetButton.accessibilityIdentifier = "reset__button"
        resetButton.setTitle("Reset", for: .normal)
        resetButton.contentHorizontalAlignment = .leading
        resetButton.addTarget(self, action: #selector(handleReset), for: .touchUpInside)

        let stack = UIStackView(arrangedSubviews: [titleLabel, contentView, resultLabel, resetButton])
        stack.axis = .vertical
        stack.spacing = 12
        stack.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(stack)

        let guide = view.safeAreaLayoutGuide
        NSLayoutConstraint.activate([
            stack.topAnchor.constraint(equalTo: guide.topAnchor, constant: 16),
            stack.leadingAnchor.constraint(equalTo: guide.leadingAnchor, constant: 16),
            stack.trailingAnchor.constraint(equalTo: guide.trailingAnchor, constant: -16),
            stack.bottomAnchor.constraint(equalTo: guide.bottomAnchor, constant: -16),
        ])
    }

    /// Pin a capability-specific view into the content slot, return it for wiring.
    @discardableResult
    func setContent(_ view: UIView) -> UIView {
        view.translatesAutoresizingMaskIntoConstraints = false
        contentView.addSubview(view)
        NSLayoutConstraint.activate([
            view.topAnchor.constraint(equalTo: contentView.topAnchor),
            view.leadingAnchor.constraint(equalTo: contentView.leadingAnchor),
            view.trailingAnchor.constraint(equalTo: contentView.trailingAnchor),
            view.bottomAnchor.constraint(equalTo: contentView.bottomAnchor),
        ])
        return view
    }

    /// A gray, full-slot interactive area with a centered hint label — reused by
    /// gesture screens (double-tap, long-press, drag targets, etc.).
    func makeArea(id: String, hint: String) -> UIView {
        let area = UIView()
        area.accessibilityIdentifier = id
        area.isUserInteractionEnabled = true
        area.backgroundColor = .systemGray5
        area.layer.cornerRadius = 8
        let label = UILabel()
        label.text = hint
        label.textColor = .secondaryLabel
        label.translatesAutoresizingMaskIntoConstraints = false
        area.addSubview(label)
        NSLayoutConstraint.activate([
            label.centerXAnchor.constraint(equalTo: area.centerXAnchor),
            label.centerYAnchor.constraint(equalTo: area.centerYAnchor),
        ])
        return area
    }

    /// Wrap views in a top-aligned vertical stack filling the content slot width —
    /// for screens that just need a few controls near the top.
    func topStack(_ views: [UIView]) -> UIView {
        let stack = UIStackView(arrangedSubviews: views)
        stack.axis = .vertical
        stack.spacing = 12
        stack.alignment = .leading
        stack.translatesAutoresizingMaskIntoConstraints = false
        let container = UIView()
        container.addSubview(stack)
        NSLayoutConstraint.activate([
            stack.topAnchor.constraint(equalTo: container.topAnchor),
            stack.leadingAnchor.constraint(equalTo: container.leadingAnchor),
            stack.trailingAnchor.constraint(lessThanOrEqualTo: container.trailingAnchor),
        ])
        return container
    }

    func setResult(_ text: String) { resultLabel.text = text }

    @objc private func handleReset() { onReset() }

    func onReset() { setResult("\u{2014}") }
}
