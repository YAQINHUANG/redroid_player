package `is`.xyz.mpv.home

import android.content.Intent
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import `is`.xyz.mpv.MPVActivity
import `is`.xyz.mpv.R
import `is`.xyz.mpv.data.entity.RecentEntity

// 屏① 最近播放列表适配器
// 显示标题 + 续播位置（mm:ss / 总时长 mm:ss）
class RecentAdapter(private val onClick: (RecentEntity) -> Unit) :
    RecyclerView.Adapter<RecentAdapter.VH>() {

    private val items = mutableListOf<RecentEntity>()

    fun submit(list: List<RecentEntity>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_recent_entry, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class VH(v: View) : RecyclerView.ViewHolder(v) {
        private val title: TextView = v.findViewById(R.id.recentTitle)
        private val meta: TextView = v.findViewById(R.id.recentMeta)

        fun bind(item: RecentEntity) {
            title.text = item.title
            meta.text = if (isCompleted(item.position, item.duration)) {
                itemView.context.getString(R.string.home_recent_completed)
            } else {
                formatMeta(item.position, item.duration)
            }
            itemView.setOnClickListener { onClick(item) }
        }

        // 续播位置 / 总时长，格式 mm:ss
        private fun formatMeta(position: Long, duration: Long): String {
            val pos = if (position > 0) formatTime(position) else "00:00"
            val dur = if (duration > 0) formatTime(duration) else "--:--"
            return "$pos / $dur"
        }

        private fun formatTime(ms: Long): String {
            val totalSec = ms / 1000
            val m = totalSec / 60
            val s = totalSec % 60
            return "%02d:%02d".format(m, s)
        }

        private fun isCompleted(positionMs: Long, durationMs: Long): Boolean {
            if (durationMs <= 0L) return false
            return positionMs >= durationMs ||
                positionMs.toDouble() / durationMs.toDouble() >= 0.95 ||
                durationMs - positionMs <= 30_000L
        }
    }
}
