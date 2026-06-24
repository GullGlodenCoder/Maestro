import UIKit

/// Input family: a text field (echo + typed result), a keyboard-state label
/// (driven by first-responder begin/end), and a copy-source + paste-target for
/// clipboard. Covers inputText / eraseText / hideKeyboard / clipboard.
class InputViewController: BaseCapabilityViewController, UITextFieldDelegate {
    private let field = UITextField()
    private let clipField = UITextField()
    private let echo = UILabel()
    private let kbState = UILabel()

    init() { super.init(title: "Input") }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    override func viewDidLoad() {
        super.viewDidLoad()

        field.accessibilityIdentifier = "input__field"
        field.borderStyle = .roundedRect
        field.placeholder = "Type here"
        field.delegate = self
        field.addTarget(self, action: #selector(inputChanged), for: .editingChanged)

        echo.accessibilityIdentifier = "input__echo"
        echo.text = "Echo:"
        echo.numberOfLines = 0

        kbState.accessibilityIdentifier = "kb__state"
        kbState.text = "Keyboard: hidden"

        let clipSource = UILabel()
        clipSource.accessibilityIdentifier = "clip__source"
        clipSource.text = "Copy me"

        clipField.accessibilityIdentifier = "clip__field"
        clipField.borderStyle = .roundedRect
        clipField.placeholder = "Paste here"
        clipField.delegate = self
        clipField.addTarget(self, action: #selector(clipChanged), for: .editingChanged)

        let stack = UIStackView(arrangedSubviews: [field, echo, kbState, clipSource, clipField])
        stack.axis = .vertical
        stack.spacing = 12
        stack.translatesAutoresizingMaskIntoConstraints = false

        // A scroll view that dismisses the keyboard on drag — this is what Maestro's
        // `hideKeyboard` relies on (it performs a small swipe and expects the app to
        // dismiss). `alwaysBounceVertical` makes even short content draggable.
        let scroll = UIScrollView()
        scroll.keyboardDismissMode = .onDrag
        scroll.alwaysBounceVertical = true
        scroll.translatesAutoresizingMaskIntoConstraints = false
        scroll.addSubview(stack)
        NSLayoutConstraint.activate([
            stack.topAnchor.constraint(equalTo: scroll.contentLayoutGuide.topAnchor),
            stack.leadingAnchor.constraint(equalTo: scroll.frameLayoutGuide.leadingAnchor),
            stack.trailingAnchor.constraint(equalTo: scroll.frameLayoutGuide.trailingAnchor),
            stack.bottomAnchor.constraint(equalTo: scroll.contentLayoutGuide.bottomAnchor),
        ])
        setContent(scroll)
        setResult("Ready")
    }

    @objc private func inputChanged() {
        let t = field.text ?? ""
        echo.text = "Echo: \(t)"
        setResult("You typed: \(t)")
    }

    @objc private func clipChanged() {
        setResult("Clipboard: \(clipField.text ?? "")")
    }

    func textFieldDidBeginEditing(_ textField: UITextField) {
        kbState.text = "Keyboard: shown"
        setResult("Keyboard: shown")
    }

    func textFieldDidEndEditing(_ textField: UITextField) {
        kbState.text = "Keyboard: hidden"
        setResult("Keyboard: hidden")
    }

    override func onReset() {
        field.text = ""
        clipField.text = ""
        echo.text = "Echo:"
        kbState.text = "Keyboard: hidden"
        view.endEditing(true)
        setResult("Ready")
    }
}
