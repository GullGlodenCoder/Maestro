package dev.maestro.demo.ui

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.ViewTreeObserver
import android.widget.EditText
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.maestro.demo.BaseCapabilityActivity
import dev.maestro.demo.R

class InputActivity : BaseCapabilityActivity() {

    private lateinit var inputField: EditText
    private lateinit var clipField: EditText
    private lateinit var kbState: TextView

    // Tracks whether the user has interacted (typed/pasted) so keyboard-hide
    // events don't overwrite "You typed: …" / "Pasted: …" results unless we're
    // in explicit hide-keyboard mode (kbFocused=true, then keyboard goes away).
    private var kbWasShown = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val v = setContentArea(R.layout.cap_input)

        inputField = v.findViewById(R.id.input__field)
        clipField = v.findViewById(R.id.clip__field)
        kbState = v.findViewById(R.id.kb__state)

        // Echo typed text into result__text as "You typed: <text>"
        inputField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                setResult("You typed: ${s.toString()}")
            }
        })

        // Watch clip__field for pasted content
        clipField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val text = s.toString()
                if (text.isNotEmpty()) {
                    setResult("Pasted: $text")
                }
            }
        })

        // Detect keyboard show/hide via WindowInsets (reliable on API 30+)
        val rootView = v.rootView ?: v
        ViewCompat.setOnApplyWindowInsetsListener(rootView) { _, insets ->
            val imeVisible = insets.isVisible(WindowInsetsCompat.Type.ime())
            val stateText = if (imeVisible) "Keyboard: shown" else "Keyboard: hidden"
            kbState.text = stateText
            if (imeVisible) {
                kbWasShown = true
            } else if (kbWasShown) {
                // Keyboard was shown and is now hidden — explicit hide event.
                // Update result to keyboard state (this is what hide_keyboard flow asserts).
                setResult("Keyboard: hidden")
                kbWasShown = false
            }
            insets
        }

        // ViewTreeObserver fallback for devices where WindowInsets don't fire reliably
        rootView.viewTreeObserver.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
            private var lastKbVisible: Boolean? = null
            override fun onGlobalLayout() {
                val insets = ViewCompat.getRootWindowInsets(rootView)
                val imeVisible = insets?.isVisible(WindowInsetsCompat.Type.ime()) ?: false
                if (imeVisible == lastKbVisible) return
                val prev = lastKbVisible
                lastKbVisible = imeVisible
                kbState.text = if (imeVisible) "Keyboard: shown" else "Keyboard: hidden"
                if (imeVisible) {
                    kbWasShown = true
                } else if (prev == true) {
                    // Transitioned from shown→hidden after user interaction
                    setResult("Keyboard: hidden")
                    kbWasShown = false
                }
                // prev == null means initial layout — don't update result
            }
        })

        setResult("You typed: ")
    }

    override fun onReset() {
        kbWasShown = false
        inputField.text.clear()
        clipField.text.clear()
        setResult("You typed: ")
    }
}
