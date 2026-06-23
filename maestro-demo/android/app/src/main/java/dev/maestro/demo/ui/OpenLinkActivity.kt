package dev.maestro.demo.ui

import android.os.Bundle
import dev.maestro.demo.BaseCapabilityActivity
import dev.maestro.demo.R

class OpenLinkActivity : BaseCapabilityActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentArea(R.layout.cap_open_link)
        // Prove the deep-link URI actually reached this activity (not just a stub screen).
        setResult("Landing: ${intent?.data}")
    }

    override fun onReset() {
        setResult("Landing: ${intent?.data}")
    }
}
