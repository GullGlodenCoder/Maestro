package dev.maestro.demo.ui
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import dev.maestro.demo.BaseCapabilityActivity
import dev.maestro.demo.R
class DoubleTapActivity : BaseCapabilityActivity() {
    private var n = 0
    private var clickCount = 0
    private val handler = Handler(Looper.getMainLooper())
    private val doubleTapTimeout = 500L // generous window for Maestro/EMUI timing

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val v = setContentArea(R.layout.cap_doubletap)
        setResult("Double-tapped: 0")
        v.findViewById<android.view.View>(R.id.dtap__area).setOnClickListener {
            clickCount++
            handler.removeCallbacksAndMessages(null)
            if (clickCount >= 2) {
                n++
                setResult("Double-tapped: $n")
                clickCount = 0
            } else {
                handler.postDelayed({ clickCount = 0 }, doubleTapTimeout)
            }
        }
    }
    override fun onReset() { n = 0; clickCount = 0; handler.removeCallbacksAndMessages(null); setResult("Double-tapped: 0") }
}
