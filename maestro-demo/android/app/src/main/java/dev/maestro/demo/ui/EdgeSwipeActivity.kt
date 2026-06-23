package dev.maestro.demo.ui

import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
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

        // On Android 10+ (API 29+) gesture-nav mode the system claims left/right edges for
        // back gestures. We exclude the full canvas so our touch handler receives those events.
        // On API 33+ we additionally register a no-op OnBackInvokedCallback at PRIORITY_OVERLAY
        // which fully swallows the predictive-back gesture before the system acts on it.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_OVERLAY,
                OnBackInvokedCallback { /* swallow back gesture — this screen is a gesture detector */ }
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Exclusion rects are in each view's local coordinate space. To cover x=0 in
            // window space we must set the rect on the DecorView (which sits at window origin),
            // not on the canvas (which starts at x=60 due to 16dp padding). We set it once
            // the canvas is laid out so we have the window height for the full-height rect.
            canvas.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                val decor = window.decorView
                decor.post {
                    val h = decor.height
                    val w = decor.width
                    decor.systemGestureExclusionRects = listOf(Rect(0, 0, w, h))
                }
            }
        }

        // Also update via canvas strokes if the touch lands inside the canvas.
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
        // Accessibility-injected gestures (Maestro's performGesture via UiAutomation) may
        // deliver only ACTION_DOWN at the edge x, followed by ACTION_UP at the end x — with
        // no ACTION_MOVE events in between. Classify immediately on ACTION_DOWN: the start x
        // alone fully determines which edge was swiped from.
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            edgeStart = ev.rawX
            classifyAndSet()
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
