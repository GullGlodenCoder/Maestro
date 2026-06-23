package dev.maestro.demo
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        val rv = findViewById<RecyclerView>(R.id.home__list)
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = Adapter(CapabilityRegistry.all)
    }
    inner class Adapter(val items: List<Capability>) : RecyclerView.Adapter<Adapter.VH>() {
        inner class VH(val tv: TextView) : RecyclerView.ViewHolder(tv)
        override fun onCreateViewHolder(p: ViewGroup, t: Int): VH {
            val tv = LayoutInflater.from(p.context).inflate(R.layout.item_capability, p, false) as TextView
            return VH(tv)
        }
        override fun getItemCount() = items.size
        override fun onBindViewHolder(h: VH, i: Int) {
            val c = items[i]
            h.tv.text = c.title
            h.tv.contentDescription = "${c.key}__entry"
            h.tv.setOnClickListener { startActivity(Intent(this@MainActivity, c.target)) }
        }
    }
}
