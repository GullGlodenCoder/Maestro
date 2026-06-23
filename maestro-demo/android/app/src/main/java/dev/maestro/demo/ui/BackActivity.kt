package dev.maestro.demo.ui

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import dev.maestro.demo.BaseCapabilityActivity
import dev.maestro.demo.R

class BackActivity : BaseCapabilityActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val v = setContentArea(R.layout.cap_back)
        setResult("Depth: 1")
        v.findViewById<Button>(R.id.nav__go_child).setOnClickListener {
            startActivity(Intent(this, BackChildActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        setResult("Depth: 1")
    }

    override fun onReset() {
        setResult("Depth: 1")
    }
}
