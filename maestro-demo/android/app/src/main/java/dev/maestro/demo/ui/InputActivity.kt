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
    private lateinit var inputEcho: TextView

    // Tracks whether the keyboard was shown so hide events are non-spurious.
    private var kbWasShown = false

    // Stored so we can remove it in onDestroy (fix listener leak).
    private var globalLayoutListener: ViewTreeObserver.OnGlobalLayoutListener? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val v = setContentArea(R.layout.cap_input)

        inputField = v.findViewById(R.id.input__field)
        clipField  = v.findViewById(R.id.clip__field)
        kbState    = v.findViewById(R.id.kb__state)
        inputEcho  = v.findViewById(R.id.input__echo)

        // Echo typed text into both result__text and input__echo.
        inputField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val typed = "You typed: ${s.toString()}"
                setResult(typed)
                inputEcho.text = typed
            }
        })

        // Watch clip__field for pasted content.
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

        val rootView = v.rootView ?: v

        // Detect keyboard show/hide via WindowInsets (reliable on API 30+).
        ViewCompat.setOnApplyWindowInsetsListener(rootView) { _, insets ->
            val imeVisible = insets.isVisible(WindowInsetsCompat.Type.ime())
            if (imeVisible) {
                kbState.text = "Keyboard: shown"
                kbWasShown = true
            } else if (kbWasShown) {
                // Keyboard was shown and is now hidden — explicit hide event.
                kbState.text = "Keyboard: hidden"
                kbWasShown = false
            }
            // When imeVisible==false and kbWasShown==false (initial layout pass),
            // we leave kbState at its neutral "Keyboard: ?" value.
            insets
        }

        // ViewTreeObserver fallback for devices where WindowInsets don't fire reliably.
        val listener = object : ViewTreeObserver.OnGlobalLayoutListener {
            private var lastKbVisible: Boolean? = null
            override fun onGlobalLayout() {
                val insets = ViewCompat.getRootWindowInsets(rootView)
                val imeVisible = insets?.isVisible(WindowInsetsCompat.Type.ime()) ?: false
                if (imeVisible == lastKbVisible) return
                val prev = lastKbVisible
                lastKbVisible = imeVisible
                if (imeVisible) {
                    kbState.text = "Keyboard: shown"
                    kbWasShown = true
                } else if (prev == true) {
                    // Transitioned from shown→hidden after user interaction.
                    kbState.text = "Keyboard: hidden"
                    kbWasShown = false
                }
                // prev == null means initial layout — leave kbState neutral.
            }
        }
        globalLayoutListener = listener
        rootView.viewTreeObserver.addOnGlobalLayoutListener(listener)

        setResult("You typed: ")
    }

    override fun onDestroy() {
        super.onDestroy()
        // Remove the layout listener to prevent a leak.
        globalLayoutListener?.let { listener ->
            val rootView = window?.decorView?.rootView
            rootView?.viewTreeObserver?.removeOnGlobalLayoutListener(listener)
        }
        globalLayoutListener = null
    }

    override fun onReset() {
        kbWasShown = false
        inputField.text.clear()
        clipField.text.clear()
        inputEcho.text = "You typed: "
        kbState.text = "Keyboard: ?"
        setResult("You typed: ")
    }
}
