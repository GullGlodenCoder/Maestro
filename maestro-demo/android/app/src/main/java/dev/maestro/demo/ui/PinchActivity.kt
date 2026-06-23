package dev.maestro.demo.ui

import android.os.Bundle
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import dev.maestro.demo.BaseCapabilityActivity
import dev.maestro.demo.R

class PinchActivity : BaseCapabilityActivity() {
    private var scale = 1f
    private var pinchDetected = false

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val root = setContentArea(R.layout.cap_pinch)
        val box = root.findViewById<View>(R.id.pinch__box)
        setResult("Scale: 1.00x")

        val sd = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                scale = (scale * d.scaleFactor).coerceIn(0.5f, 4f)
                box.scaleX = scale; box.scaleY = scale
                // Text must be exactly "Pinched" for assertVisible regex full-match
                setResult("Pinched")
                pinchDetected = true
                return true
            }
        })

        val touchHandler: (View, MotionEvent) -> Boolean = handler@{ _, e ->
            sd.onTouchEvent(e)
            // Fallback: detect multi-touch via ACTION_POINTER_DOWN or pointerCount >= 2.
            // ScaleGestureDetector may not fire on EMUI with synthetic pinch gestures.
            val action = e.actionMasked
            if ((action == MotionEvent.ACTION_POINTER_DOWN || e.pointerCount >= 2) && !pinchDetected) {
                setResult("Pinched")
                pinchDetected = true
            }
            true
        }

        // Set on the box (where Maestro's pinch targets by ID) and root as fallback
        box.setOnTouchListener(touchHandler)
        root.setOnTouchListener(touchHandler)
    }

    override fun onReset() {
        scale = 1f
        pinchDetected = false
        setResult("Scale: 1.00x")
    }
}
