import UIKit

/// ScrollUntilVisible: a list with a TARGET row deep down (`suv__target`);
/// reaching it flips the result label to "Reached target".
class ScrollUntilVisibleViewController: BaseCapabilityViewController, UITableViewDataSource, UITableViewDelegate {
    private let table = UITableView()
    private let targetRow = 20

    init() { super.init(title: "ScrollUntilVisible") }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    override func viewDidLoad() {
        super.viewDidLoad()
        table.accessibilityIdentifier = "suv__list"
        table.dataSource = self
        table.delegate = self
        table.register(UITableViewCell.self, forCellReuseIdentifier: "c")
        setContent(table)
        setResult("Scroll to find target")
    }

    func tableView(_ t: UITableView, numberOfRowsInSection s: Int) -> Int { 30 }
    func tableView(_ t: UITableView, cellForRowAt ip: IndexPath) -> UITableViewCell {
        let cell = t.dequeueReusableCell(withIdentifier: "c", for: ip)
        if ip.row == targetRow {
            cell.textLabel?.text = "TARGET"
            cell.accessibilityIdentifier = "suv__target"
            cell.accessibilityLabel = "TARGET"
        } else {
            cell.textLabel?.text = "Row \(ip.row)"
            cell.accessibilityIdentifier = nil
            cell.accessibilityLabel = nil
        }
        return cell
    }

    func tableView(_ t: UITableView, willDisplay cell: UITableViewCell, forRowAt ip: IndexPath) {
        if ip.row == targetRow { setResult("Reached target") }
    }

    override func onReset() {
        table.setContentOffset(.zero, animated: false)
        setResult("Scroll to find target")
    }
}
