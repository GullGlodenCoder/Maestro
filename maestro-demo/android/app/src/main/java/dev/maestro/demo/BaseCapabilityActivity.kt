package dev.maestro.demo
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

abstract class BaseCapabilityActivity : AppCompatActivity() {
    private lateinit var resultText: TextView
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_base_capability)
        findViewById<TextView>(R.id.title__text).text = title
        resultText = findViewById(R.id.result__text)
        findViewById<View>(R.id.reset__button).setOnClickListener { onReset() }
    }
    protected fun setContentArea(layoutRes: Int): View {
        val slot = findViewById<android.widget.FrameLayout>(R.id.content__slot)
        return layoutInflater.inflate(layoutRes, slot, true)
    }
    protected fun setResult(text: String) { resultText.text = text }
    protected open fun onReset() { setResult("—") }
}
