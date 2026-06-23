import UIKit

/// Scroll: a long list whose result label tracks the first visible row index.
class ScrollViewController: BaseCapabilityViewController, UITableViewDataSource, UITableViewDelegate {
    private let table = UITableView()

    init() { super.init(title: "Scroll") }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    override func viewDidLoad() {
        super.viewDidLoad()
        table.accessibilityIdentifier = "scroll__list"
        table.dataSource = self
        table.delegate = self
        table.register(UITableViewCell.self, forCellReuseIdentifier: "c")
        setContent(table)
        setResult("Top: 0")
    }

    func tableView(_ t: UITableView, numberOfRowsInSection s: Int) -> Int { 100 }
    func tableView(_ t: UITableView, cellForRowAt ip: IndexPath) -> UITableViewCell {
        let cell = t.dequeueReusableCell(withIdentifier: "c", for: ip)
        cell.textLabel?.text = "Item \(ip.row)"
        return cell
    }

    func scrollViewDidScroll(_ scrollView: UIScrollView) {
        if let top = table.indexPathsForVisibleRows?.first?.row { setResult("Top: \(top)") }
    }

    override func onReset() {
        table.setContentOffset(.zero, animated: false)
        setResult("Top: 0")
    }
}
