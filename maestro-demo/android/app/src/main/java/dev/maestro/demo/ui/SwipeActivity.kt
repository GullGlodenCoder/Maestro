package dev.maestro.demo.ui
import android.os.Bundle
import dev.maestro.demo.BaseCapabilityActivity
import dev.maestro.demo.R
import dev.maestro.demo.TrailCanvasView
class SwipeActivity : BaseCapabilityActivity() {
    private lateinit var canvas: TrailCanvasView
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        canvas = setContentArea(R.layout.cap_swipe).findViewById(R.id.swipe__canvas)
        setResult("Swipe: —")
        canvas.onStroke = { _, dir -> setResult("Swipe: $dir") }
    }
    override fun onReset() { canvas.clear(); setResult("Swipe: —") }
}
