import UIKit

/// PressKey: a focused text field reports the last key Maestro pressed.
/// On iOS `pressKey` synthesizes keyboard text input into the focused field, so
/// we capture it via the field's change/return handlers rather than `pressesBegan`.
class PressKeyViewController: BaseCapabilityViewController, UITextFieldDelegate {
    private let field = UITextField()

    init() { super.init(title: "PressKey") }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    override func viewDidLoad() {
        super.viewDidLoad()
        field.accessibilityIdentifier = "key__field"
        field.borderStyle = .roundedRect
        field.placeholder = "Press a key (e.g. Enter)"
        field.autocorrectionType = .no
        field.delegate = self
        setContent(topStack([field]))
        setResult("Key: \u{2014}")
    }

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        field.becomeFirstResponder()
    }

    func textField(_ textField: UITextField, shouldChangeCharactersIn range: NSRange,
                   replacementString string: String) -> Bool {
        if string.isEmpty { setResult("Key: BACKSPACE"); return false }
        if string.contains("\n") || string.contains("\r") || string.contains("\u{3}") {
            setResult("Key: ENTER"); return false
        }
        if string == " " { setResult("Key: SPACE"); return false }
        if string == "\t" { setResult("Key: TAB"); return false }
        setResult("Key: \(string.uppercased())")
        return false
    }

    func textFieldShouldReturn(_ textField: UITextField) -> Bool {
        setResult("Key: ENTER")
        return false
    }

    override func onReset() {
        field.text = ""
        setResult("Key: \u{2014}")
    }
}
