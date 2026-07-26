package `is`.xyz.mpv.fileoperation

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import `is`.xyz.mpv.R

/**
 * 传输列表适配器（屏㉑）。
 *
 * 将 [FileOperationTask] 列表绑定到 [R.layout.item_transfer]。
 * 格式化逻辑委托给 [TransferItemFormatter]（可单测）。
 *
 * @param stringResolver 字符串资源解析器（resId → 字符串）
 * @param onCancel 取消回调（taskId）
 */
class TransferListAdapter(
    private val stringResolver: (Int) -> String,
    private val onCancel: (String) -> Unit
) : RecyclerView.Adapter<TransferListAdapter.VH>() {

    private val items = mutableListOf<FileOperationTask>()
    private val formatter = TransferItemFormatter()

    /** 提交新列表，按 id 差异更新 */
    fun submit(list: List<FileOperationTask>) {
        val oldIds = items.map { it.id }
        val newIds = list.map { it.id }
        if (oldIds != newIds) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        } else {
            // id 列表相同，原地更新数据并刷新可见项
            for (i in items.indices) {
                items[i] = list[i]
            }
            notifyItemRangeChanged(0, items.size)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_transfer, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val task = items[position]
        val item = formatter.format(task, stringResolver)
        holder.taskId = task.id
        holder.fileName.text = item.fileName
        holder.stateLabel.text = item.stateLabel
        holder.dstPath.text = item.dstLabel
        holder.progressBar.progress = item.percent
        holder.percentText.text = "${item.percent}%"
        holder.btnCancel.visibility = if (item.showCancel) View.VISIBLE else View.GONE
        holder.btnCancel.setOnClickListener { onCancel(task.id) }
        if (item.showSpeedEta && item.speedText != null) {
            holder.speedText.text = item.speedText
            holder.speedText.visibility = View.VISIBLE
        } else {
            holder.speedText.visibility = View.GONE
        }
        if (item.showSpeedEta && item.etaText != null) {
            holder.etaText.text = item.etaText
            holder.etaText.visibility = View.VISIBLE
        } else {
            holder.etaText.visibility = View.GONE
        }
    }

    override fun getItemCount(): Int = items.size

    class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        var taskId: String? = null
        val fileName: TextView = itemView.findViewById(R.id.fileName)
        val stateLabel: TextView = itemView.findViewById(R.id.stateLabel)
        val dstPath: TextView = itemView.findViewById(R.id.dstPath)
        val progressBar: ProgressBar = itemView.findViewById(R.id.progressBar)
        val percentText: TextView = itemView.findViewById(R.id.percentText)
        val speedText: TextView = itemView.findViewById(R.id.speedText)
        val etaText: TextView = itemView.findViewById(R.id.etaText)
        val btnCancel: Button = itemView.findViewById(R.id.btnCancel)
    }
}
