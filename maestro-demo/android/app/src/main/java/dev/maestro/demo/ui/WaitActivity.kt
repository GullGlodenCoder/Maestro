package dev.maestro.demo.ui

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.TextView
import dev.maestro.demo.BaseCapabilityActivity
import dev.maestro.demo.R

class WaitActivity : BaseCapabilityActivity() {

    private lateinit var doneView: TextView
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val v = setContentArea(R.layout.cap_wait)
        doneView = v.findViewById(R.id.wait__done)
        v.findViewById<View>(R.id.wait__start).setOnClickListener {
            setResult("Waiting…")
            doneView.visibility = View.GONE
            handler.postDelayed({
                doneView.visibility = View.VISIBLE
                setResult("Done!")
            }, 2000L)
        }
        setResult("—")
    }

    override fun onReset() {
        handler.removeCallbacksAndMessages(null)
        doneView.visibility = View.GONE
        setResult("—")
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
