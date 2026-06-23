package dev.maestro.demo.ui

import android.os.Bundle
import android.view.View
import dev.maestro.demo.BaseCapabilityActivity
import dev.maestro.demo.R

class AssertVisibleActivity : BaseCapabilityActivity() {

    private lateinit var target: View
    private var visible = false

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val v = setContentArea(R.layout.cap_assert_visible)
        target = v.findViewById(R.id.vis__target)
        v.findViewById<View>(R.id.vis__toggle).setOnClickListener {
            visible = !visible
            target.visibility = if (visible) View.VISIBLE else View.GONE
            setResult(if (visible) "Target visible" else "Target hidden")
        }
        setResult("Target hidden")
    }

    override fun onReset() {
        visible = false
        target.visibility = View.GONE
        setResult("Target hidden")
    }
}
