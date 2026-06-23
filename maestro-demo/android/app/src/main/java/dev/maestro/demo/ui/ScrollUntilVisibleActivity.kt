package dev.maestro.demo.ui
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dev.maestro.demo.BaseCapabilityActivity
import dev.maestro.demo.R

class ScrollUntilVisibleActivity : BaseCapabilityActivity() {

    companion object {
        private const val TARGET_POSITION = 59
        private const val VIEW_TYPE_NORMAL = 0
        private const val VIEW_TYPE_TARGET = 1
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val view = setContentArea(R.layout.cap_suv)
        val rv = view.findViewById<RecyclerView>(R.id.suv__list)
        rv.layoutManager = LinearLayoutManager(this)
        setResult("Waiting…")

        rv.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun getItemCount() = 100

            override fun getItemViewType(position: Int) =
                if (position == TARGET_POSITION) VIEW_TYPE_TARGET else VIEW_TYPE_NORMAL

            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val layoutRes = if (viewType == VIEW_TYPE_TARGET) R.layout.item_suv_target else R.layout.item_suv
                val tv = LayoutInflater.from(parent.context).inflate(layoutRes, parent, false) as TextView
                return object : RecyclerView.ViewHolder(tv) {}
            }

            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                val tv = holder.itemView as TextView
                if (position == TARGET_POSITION) {
                    // text is already set in XML as "TARGET"
                    setResult("Reached target")
                } else {
                    tv.text = "Item $position"
                }
            }
        }
    }

    override fun onReset() {
        setResult("Waiting…")
    }
}
