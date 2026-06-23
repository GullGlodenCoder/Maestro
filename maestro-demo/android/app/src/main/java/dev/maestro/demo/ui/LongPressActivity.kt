package dev.maestro.demo.ui
import android.os.Bundle
import dev.maestro.demo.BaseCapabilityActivity
import dev.maestro.demo.R
class LongPressActivity : BaseCapabilityActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val v = setContentArea(R.layout.cap_longpress)
        setResult("Idle")
        v.findViewById<android.view.View>(R.id.lp__area).setOnLongClickListener {
            setResult("Long-pressed"); true
        }
    }
    override fun onReset() { setResult("Idle") }
}
