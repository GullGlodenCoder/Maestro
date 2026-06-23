package dev.maestro.demo.ui
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dev.maestro.demo.BaseCapabilityActivity
import dev.maestro.demo.R

class ScrollActivity : BaseCapabilityActivity() {
    private lateinit var layoutManager: LinearLayoutManager
    private lateinit var rv: RecyclerView

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val view = setContentArea(R.layout.cap_scroll)
        rv = view.findViewById(R.id.scroll__list)
        layoutManager = LinearLayoutManager(this)
        rv.layoutManager = layoutManager
        rv.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun getItemCount() = 100
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val tv = LayoutInflater.from(parent.context).inflate(R.layout.item_scroll, parent, false) as TextView
                return object : RecyclerView.ViewHolder(tv) {}
            }
            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                (holder.itemView as TextView).text = "Item $position"
            }
        }
        setResult("Top: 0")
        rv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                updateResult()
            }
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                updateResult()
            }
        })
    }

    private fun updateResult() {
        val pos = layoutManager.findFirstVisibleItemPosition()
        if (pos >= 0) setResult("Top: $pos")
    }

    override fun onReset() {
        rv.scrollToPosition(0)
        setResult("Top: 0")
    }
}
