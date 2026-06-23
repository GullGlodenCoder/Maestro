package dev.maestro.demo.ui

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.MotionEvent
import android.widget.HorizontalScrollView
import dev.maestro.demo.BaseCapabilityActivity
import dev.maestro.demo.R

class SwipeRowActionActivity : BaseCapabilityActivity() {

    private lateinit var hsv: HorizontalScrollView

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val view = setContentArea(R.layout.cap_row)
        hsv = view.findViewById(R.id.row__item)

        setResult("Swipe row left to reveal action")

        // Density-aware threshold (~150dp regardless of screen density)
        val threshold = (150 * resources.displayMetrics.density).toInt()

        // Primary: scroll-change listener (fires when HorizontalScrollView scrolls via any mechanism)
        hsv.setOnScrollChangeListener { _, scrollX, _, _, _ ->
            if (scrollX > threshold) {
                setResult("Action revealed")
            }
        }

        // Fallback: touch listener tracking cumulative horizontal displacement past ~150dp.
        // Maestro's swipeRowAction may inject motion events that move child views directly
        // without triggering the scroll-change callback on EMUI. We track ACTION_MOVE
        // displacement to cover that path.
        var touchStartX = 0f
        var actionRevealed = false

        hsv.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    touchStartX = event.rawX
                    actionRevealed = false
                    false // don't consume — let HorizontalScrollView handle scrolling
                }
                MotionEvent.ACTION_MOVE -> {
                    val dX = touchStartX - event.rawX // positive = leftward drag
                    if (!actionRevealed && dX > threshold) {
                        actionRevealed = true
                        setResult("Action revealed")
                    }
                    false
                }
                else -> false
            }
        }
    }

    override fun onReset() {
        hsv.scrollTo(0, 0)
        setResult("Swipe row left to reveal action")
    }
}
