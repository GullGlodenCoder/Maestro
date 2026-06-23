package dev.maestro.demo.ui

import android.graphics.Rect
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import dev.maestro.demo.BaseCapabilityActivity
import dev.maestro.demo.R

class DragAndDropActivity : BaseCapabilityActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val root = setContentArea(R.layout.cap_drag)
        val source = root.findViewById<View>(R.id.drag__source)
        val target = root.findViewById<View>(R.id.drag__target)
        setResult("Drag: waiting")

        var dxOffset = 0f
        var dyOffset = 0f

        source.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    dxOffset = e.rawX - v.x
                    dyOffset = e.rawY - v.y
                }
                MotionEvent.ACTION_MOVE -> {
                    v.x = e.rawX - dxOffset
                    v.y = e.rawY - dyOffset
                }
                MotionEvent.ACTION_UP -> {
                    val targetRect = Rect()
                    target.getGlobalVisibleRect(targetRect)
                    if (targetRect.contains(e.rawX.toInt(), e.rawY.toInt())) {
                        target.setBackgroundColor(android.graphics.Color.parseColor("#4CAF50"))
                        setResult("Dropped")
                    }
                }
            }
            true
        }
    }

    override fun onReset() {
        setResult("Drag: waiting")
    }
}
