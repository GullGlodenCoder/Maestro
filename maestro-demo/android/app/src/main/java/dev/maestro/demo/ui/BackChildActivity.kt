package dev.maestro.demo.ui

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import dev.maestro.demo.R

// Intentionally does NOT extend BaseCapabilityActivity: this is a 2nd-level sub-screen
// of the Back capability (exposing nav__depth directly), not a top-level capability screen.
class BackChildActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.cap_back_child)
    }
}
