package dev.maestro.demo.ui

import android.os.Bundle
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.widget.TextView
import dev.maestro.demo.BaseCapabilityActivity
import dev.maestro.demo.R

class PressKeyActivity : BaseCapabilityActivity() {

    private lateinit var keyLastView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val v = setContentArea(R.layout.cap_press_key)
        keyLastView = v.findViewById(R.id.key__last)
        setResult("Key: —")
    }

    private fun recordKey(name: String) {
        keyLastView.text = "Key: $name"
        setResult("Key: $name")
        // Flush accessibility node so Maestro reads the updated text immediately.
        keyLastView.sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val name = KeyEvent.keyCodeToString(event.keyCode).removePrefix("KEYCODE_")
        // BACK is intentionally not recorded: the activity finishes on BACK, so any
        // written result can't be asserted. Let it fall through to the system immediately.
        if (name == "BACK") return super.dispatchKeyEvent(event)
        // Record on both DOWN and UP: Maestro's UiAutomation intercepts ACTION_DOWN on
        // HyperOS/Android 16, delivering only ACTION_UP to the app window. Recording on
        // UP ensures the event is always captured. If DOWN also arrives it harmlessly
        // overwrites with the same value. Consume so focused views (e.g. Reset button)
        // don't handle ENTER as a click and revert the result via onReset().
        if (event.action == KeyEvent.ACTION_DOWN || event.action == KeyEvent.ACTION_UP) {
            recordKey(name)
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onReset() {
        keyLastView.text = "Key: —"
        setResult("Key: —")
    }
}
