package `is`.xyz.mpv.home

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import `is`.xyz.mpv.R

// 屏② 侧栏抽屉适配器
// 条目类型：主页/本地/回收站(角标)/NAS多根/快速访问/设置
class DrawerAdapter(private val onClick: (DrawerEntry) -> Unit) :
    RecyclerView.Adapter<DrawerAdapter.VH>() {

    private val items = mutableListOf<DrawerEntry>()

    fun submit(list: List<DrawerEntry>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_drawer_entry, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class VH(v: View) : RecyclerView.ViewHolder(v) {
        private val icon: ImageView = v.findViewById(R.id.drawerIcon)
        private val title: TextView = v.findViewById(R.id.drawerTitle)
        private val badge: TextView = v.findViewById(R.id.drawerBadge)

        fun bind(item: DrawerEntry) {
            title.text = item.title
            if (item.iconRes != null) {
                icon.visibility = View.VISIBLE
                icon.setImageResource(item.iconRes)
            } else {
                icon.visibility = View.GONE
            }
            // 仅回收站类型显示角标
            if (item.type == DrawerItemType.RECYCLE_BIN && item.badgeCount > 0) {
                badge.visibility = View.VISIBLE
                badge.text = item.badgeCount.toString()
            } else {
                badge.visibility = View.GONE
            }
            itemView.setOnClickListener { onClick(item) }
        }
    }
}
