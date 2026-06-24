import UIKit

/// Home screen: a scrollable column of capability buttons. A non-virtualized
/// UIScrollView + UIStackView (rather than a UITableView) keeps every row in the
/// hierarchy with a stable frame, so Maestro's scroll-to-and-tap resolves the
/// correct row even for capabilities far down the list. Tapping a button pushes
/// its screen onto the nav stack (clean back stack for navigation testing).
class HomeViewController: UIViewController {
    private let items = CapabilityRegistry.all

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .systemBackground
        title = "Maestro Capability Demo"
        navigationController?.navigationBar.prefersLargeTitles = true

        let scroll = UIScrollView()
        scroll.accessibilityIdentifier = "home__list"
        scroll.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(scroll)

        let stack = UIStackView()
        stack.axis = .vertical
        stack.spacing = 0
        stack.translatesAutoresizingMaskIntoConstraints = false
        scroll.addSubview(stack)

        for (i, c) in items.enumerated() {
            stack.addArrangedSubview(makeRow(title: c.title, key: c.key, tag: i))
            let sep = UIView()
            sep.backgroundColor = .separator
            sep.translatesAutoresizingMaskIntoConstraints = false
            sep.heightAnchor.constraint(equalToConstant: 0.5).isActive = true
            stack.addArrangedSubview(sep)
        }

        NSLayoutConstraint.activate([
            scroll.topAnchor.constraint(equalTo: view.topAnchor),
            scroll.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            scroll.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            scroll.bottomAnchor.constraint(equalTo: view.bottomAnchor),
            stack.topAnchor.constraint(equalTo: scroll.contentLayoutGuide.topAnchor),
            stack.leadingAnchor.constraint(equalTo: scroll.contentLayoutGuide.leadingAnchor),
            stack.trailingAnchor.constraint(equalTo: scroll.contentLayoutGuide.trailingAnchor),
            stack.bottomAnchor.constraint(equalTo: scroll.contentLayoutGuide.bottomAnchor),
            stack.widthAnchor.constraint(equalTo: scroll.frameLayoutGuide.widthAnchor),
        ])
    }

    private func makeRow(title: String, key: String, tag: Int) -> UIButton {
        let b = UIButton(type: .system)
        b.accessibilityIdentifier = "\(key)__entry"
        b.setTitle(title, for: .normal)
        b.titleLabel?.font = .systemFont(ofSize: 18)
        b.contentHorizontalAlignment = .leading
        b.titleEdgeInsets = UIEdgeInsets(top: 0, left: 20, bottom: 0, right: 20)
        b.tag = tag
        b.heightAnchor.constraint(equalToConstant: 52).isActive = true
        b.addTarget(self, action: #selector(openCapability(_:)), for: .touchUpInside)
        return b
    }

    @objc private func openCapability(_ sender: UIButton) {
        navigationController?.pushViewController(items[sender.tag].make(), animated: true)
    }
}
