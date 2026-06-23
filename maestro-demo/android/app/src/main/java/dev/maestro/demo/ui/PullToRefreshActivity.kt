package dev.maestro.demo.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import dev.maestro.demo.BaseCapabilityActivity
import dev.maestro.demo.R

class PullToRefreshActivity : BaseCapabilityActivity() {

    private var refreshCount = 0
    private val items = mutableListOf<String>()
    private lateinit var adapter: ItemAdapter
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var rv: RecyclerView

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val view = setContentArea(R.layout.cap_pull)
        swipeRefresh = view.findViewById(R.id.pull__refresh)
        rv = view.findViewById(R.id.pull__list)

        // Seed initial items
        repeat(10) { items.add("Item $it") }

        adapter = ItemAdapter(items)
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = adapter

        setResult("Refreshed: 0")

        swipeRefresh.setOnRefreshListener {
            refreshCount++
            items.add(0, "Refresh #$refreshCount")
            adapter.notifyItemInserted(0)
            rv.scrollToPosition(0)
            setResult("Refreshed: $refreshCount")
            swipeRefresh.isRefreshing = false
        }
    }

    override fun onReset() {
        refreshCount = 0
        items.clear()
        repeat(10) { items.add("Item $it") }
        adapter.notifyDataSetChanged()
        rv.scrollToPosition(0)
        setResult("Refreshed: 0")
    }

    private class ItemAdapter(private val data: MutableList<String>) :
        RecyclerView.Adapter<ItemAdapter.VH>() {

        inner class VH(val tv: TextView) : RecyclerView.ViewHolder(tv)

        override fun getItemCount() = data.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val tv = LayoutInflater.from(parent.context)
                .inflate(android.R.layout.simple_list_item_1, parent, false) as TextView
            return VH(tv)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            holder.tv.text = data[position]
        }
    }
}
