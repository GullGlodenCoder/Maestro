package dev.maestro.demo.ui

import android.os.Bundle
import android.widget.TextView
import dev.maestro.demo.BaseCapabilityActivity
import dev.maestro.demo.R

class LifecycleActivity : BaseCapabilityActivity() {

    private lateinit var counterView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val v = setContentArea(R.layout.cap_lifecycle)
        counterView = v.findViewById(R.id.life__counter)

        val prefs = getSharedPreferences("lifecycle", MODE_PRIVATE)
        val count = prefs.getInt("launch_count", 0) + 1
        prefs.edit().putInt("launch_count", count).apply()

        counterView.text = "Launches: $count"
        setResult("Launches: $count")
    }

    override fun onReset() {
        val prefs = getSharedPreferences("lifecycle", MODE_PRIVATE)
        prefs.edit().putInt("launch_count", 0).apply()
        counterView.text = "Launches: 0"
        setResult("Launches: 0")
    }
}
