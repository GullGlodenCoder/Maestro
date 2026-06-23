package dev.maestro.demo.ui
import android.os.Bundle
import dev.maestro.demo.BaseCapabilityActivity
import dev.maestro.demo.R
class TapActivity : BaseCapabilityActivity() {
    private var count = 0
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val v = setContentArea(R.layout.cap_tap)
        setResult("Tapped: 0")
        v.findViewById<android.widget.Button>(R.id.tap__button).setOnClickListener {
            count++; setResult("Tapped: $count")
        }
    }
    override fun onReset() { count = 0; setResult("Tapped: 0") }
}
