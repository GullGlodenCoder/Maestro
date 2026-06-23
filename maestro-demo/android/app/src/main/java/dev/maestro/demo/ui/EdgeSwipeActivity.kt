package dev.maestro.demo.ui

import android.os.Bundle
import android.view.MotionEvent
import dev.maestro.demo.BaseCapabilityActivity
import dev.maestro.demo.R
import dev.maestro.demo.TrailCanvasView

class EdgeSwipeActivity : BaseCapabilityActivity() {
    private lateinit var canvas: TrailCanvasView
    private var edgeStart = 0f
    private var swipeInProgress = false

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        canvas = setContentArea(R.layout.cap_edge).findViewById(R.id.edge__canvas)
        setResult("Edge: —")

        // Also update via canvas strokes if the touch does land inside the canvas.
        canvas.onStroke = { _, _ ->
            classifyAndSet()
        }
    }

    /**
     * Activity-level touch interception: fires before any child view, so it
     * captures gestures that start in the layout padding (e.g. x < 48px for 16dp
     * padding at xxhdpi) where the canvas wouldn't receive ACTION_DOWN.
     * Maestro's `edgeSwipe from LEFT` starts at x=0 which is in that padding zone.
     */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                edgeStart = ev.rawX
                swipeInProgress = true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (swipeInProgress) {
                    // Only classify if there was meaningful horizontal movement
                    val dx = ev.rawX - edgeStart
                    if (Math.abs(dx) > 20) {
                        classifyAndSet()
                    }
                    swipeInProgress = false
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun classifyAndSet() {
        val screenWidth = windowManager.defaultDisplay.width.toFloat()
        val from = when {
            edgeStart < screenWidth * 0.2f -> "LEFT"
            edgeStart > screenWidth * 0.8f -> "RIGHT"
            else -> "CENTER"
        }
        setResult("Edge: $from")
    }

    override fun onReset() {
        canvas.clear()
        edgeStart = 0f
        swipeInProgress = false
        setResult("Edge: —")
    }
}
