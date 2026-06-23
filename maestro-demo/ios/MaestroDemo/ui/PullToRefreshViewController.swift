import UIKit

/// PullToRefresh: a list with a UIRefreshControl; each refresh bumps a counter
/// and prepends a row.
class PullToRefreshViewController: BaseCapabilityViewController, UITableViewDataSource {
    private let table = UITableView()
    private let refresh = UIRefreshControl()
    private var count = 0
    private var rows = (0..<6).map { "Row \($0)" }

    init() { super.init(title: "PullToRefresh") }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    override func viewDidLoad() {
        super.viewDidLoad()
        table.accessibilityIdentifier = "pull__list"
        table.dataSource = self
        table.register(UITableViewCell.self, forCellReuseIdentifier: "c")
        refresh.addTarget(self, action: #selector(handleRefresh), for: .valueChanged)
        table.refreshControl = refresh
        setContent(table)
        setResult("Refreshed: 0")
    }

    func tableView(_ t: UITableView, numberOfRowsInSection s: Int) -> Int { rows.count }
    func tableView(_ t: UITableView, cellForRowAt ip: IndexPath) -> UITableViewCell {
        let cell = t.dequeueReusableCell(withIdentifier: "c", for: ip)
        cell.textLabel?.text = rows[ip.row]
        return cell
    }

    @objc private func handleRefresh() {
        count += 1
        rows.insert("Refreshed #\(count)", at: 0)
        table.reloadData()
        setResult("Refreshed: \(count)")
        refresh.endRefreshing()
    }

    override func onReset() {
        count = 0
        rows = (0..<6).map { "Row \($0)" }
        table.reloadData()
        setResult("Refreshed: 0")
    }
}
