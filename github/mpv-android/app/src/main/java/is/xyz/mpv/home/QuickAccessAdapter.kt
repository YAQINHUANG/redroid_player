package `is`.xyz.mpv.home

import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import `is`.xyz.mpv.R
import `is`.xyz.mpv.data.entity.QuickAccessEntity

// 快速访问列表适配器，复用 item_browser_entry 布局
class QuickAccessAdapter(
    private val onClick: (QuickAccessEntity) -> Unit
) : RecyclerView.Adapter<QuickAccessAdapter.VH>() {

    private val items = mutableListOf<QuickAccessEntity>()

    fun submit(list: List<QuickAccessEntity>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_browser_entry, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.name.text = item.displayName
        holder.meta.text = if (item.type == "smb_dir")
            holder.itemView.context.getString(R.string.quick_access_folder)
        else
            holder.itemView.context.getString(R.string.quick_access_video)
        holder.itemView.setOnClickListener { onClick(item) }
    }

    override fun getItemCount(): Int = items.size

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val name: TextView = v.findViewById(R.id.entryName)
        val meta: TextView = v.findViewById(R.id.entryMeta)
    }
}
