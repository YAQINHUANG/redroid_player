package `is`.xyz.mpv.fileoperation

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import `is`.xyz.mpv.R

/**
 * 传输列表适配器（屏㉕）。
 *
 * 将 [FileOperationTask] 列表绑定到 [R.layout.item_transfer]，并在分区头插入
 * [R.layout.item_transfer_section]（M-2：进行中/已完成）。
 *
 * 视图类型：
 * - [TYPE_SECTION]  分区标题（进行中 / 已完成）
 * - [TYPE_TASK]     任务行
 *
 * 排序规则：
 * - 活跃任务（QUEUED/RUNNING/AWAITING_CONFLICT）置顶，按提交顺序保留
 * - 终态任务（COMPLETED/FAILED/CANCELED）置底，按完成时间倒序保留
 *
 * @param stringResolver 字符串资源解析器（resId → 字符串）
 * @param onCancel 取消回调（taskId）
 */
class TransferListAdapter(
    private val stringResolver: (Int) -> String,
    private val onCancel: (String) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    /** 列表元素：分区头或任务行 */
    private sealed interface Row {
        data class Section(val titleRes: Int) : Row
        data class Task(val task: FileOperationTask) : Row
    }

    private val rows = mutableListOf<Row>()
    private val formatter = TransferItemFormatter()

    /** 提交新列表，按 id 差异更新（结构变更才整体刷新） */
    fun submit(list: List<FileOperationTask>) {
        val newRows = buildRows(list)
        val oldKey = rowsKey(rows)
        val newKey = rowsKey(newRows)
        if (oldKey != newKey) {
            rows.clear()
            rows.addAll(newRows)
            notifyDataSetChanged()
        } else {
            // 结构相同，原地更新任务行数据并刷新可见项
            for (i in rows.indices) {
                val old = rows[i]
                val new = newRows[i]
                if (old is Row.Task && new is Row.Task) {
                    rows[i] = new
                }
            }
            notifyItemRangeChanged(0, rows.size)
        }
    }

    /** 构建"分区头 + 任务"扁平列表 */
    private fun buildRows(list: List<FileOperationTask>): List<Row> {
        if (list.isEmpty()) return emptyList()
        val active = list.filter { it.state in ACTIVE_STATES }
        val terminal = list.filter { it.state !in ACTIVE_STATES }
        val result = mutableListOf<Row>()
        if (active.isNotEmpty()) {
            result += Row.Section(R.string.file_op_in_progress)
            result += active.map { Row.Task(it) }
        }
        if (terminal.isNotEmpty()) {
            result += Row.Section(R.string.file_op_completed)
            result += terminal.map { Row.Task(it) }
        }
        return result
    }

    /** 行结构唯一键：用于检测是否需要整体刷新 */
    private fun rowsKey(rows: List<Row>): String =
        rows.joinToString("|") {
            when (it) {
                is Row.Section -> "S${it.titleRes}"
                is Row.Task -> "T${it.task.id}"
            }
        }

    override fun getItemViewType(position: Int): Int = when (rows[position]) {
        is Row.Section -> TYPE_SECTION
        is Row.Task -> TYPE_TASK
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_SECTION -> SectionVH(inflater.inflate(R.layout.item_transfer_section, parent, false))
            else -> VH(inflater.inflate(R.layout.item_transfer, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is Row.Section -> (holder as SectionVH).bind(row.titleRes)
            is Row.Task -> (holder as VH).bind(row.task)
        }
    }

    override fun getItemCount(): Int = rows.size

    // ---------- 任务行 ViewHolder ----------

    inner class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        var taskId: String? = null
        val fileName: TextView = itemView.findViewById(R.id.fileName)
        val stateLabel: TextView = itemView.findViewById(R.id.stateLabel)
        val dstPath: TextView = itemView.findViewById(R.id.dstPath)
        val detailText: TextView = itemView.findViewById(R.id.detailText)
        val progressBar: ProgressBar = itemView.findViewById(R.id.progressBar)
        val percentText: TextView = itemView.findViewById(R.id.percentText)
        val bytesText: TextView = itemView.findViewById(R.id.bytesText)
        val speedText: TextView = itemView.findViewById(R.id.speedText)
        val etaText: TextView = itemView.findViewById(R.id.etaText)
        val btnCancel: Button = itemView.findViewById(R.id.btnCancel)

        fun bind(task: FileOperationTask) {
            val item = formatter.format(task, stringResolver)
            taskId = task.id
            fileName.text = item.fileName
            stateLabel.text = item.stateLabel
            dstPath.text = item.dstLabel
            if (item.detailText != null) {
                detailText.text = item.detailText
                detailText.setTextColor(
                    ContextCompat.getColor(
                        itemView.context,
                        if (item.detailWarning) R.color.ui_warn else R.color.ui_bad
                    )
                )
                detailText.visibility = View.VISIBLE
            } else {
                detailText.visibility = View.GONE
            }
            progressBar.progress = item.percent
            percentText.text = "${item.percent}%"
            btnCancel.visibility = if (item.showCancel) View.VISIBLE else View.GONE
            btnCancel.setOnClickListener { onCancel(task.id) }
            // H-3：bytesText 仅 RUNNING 文件任务显示（与 speed/ETA 同条件）
            if (item.showSpeedEta && item.bytesText != null) {
                bytesText.text = item.bytesText
                bytesText.visibility = View.VISIBLE
            } else {
                bytesText.visibility = View.GONE
            }
            if (item.showSpeedEta && item.speedText != null) {
                speedText.text = item.speedText
                speedText.visibility = View.VISIBLE
            } else {
                speedText.visibility = View.GONE
            }
            if (item.showSpeedEta && item.etaText != null) {
                etaText.text = item.etaText
                etaText.visibility = View.VISIBLE
            } else {
                etaText.visibility = View.GONE
            }
        }
    }

    // ---------- 分区头 ViewHolder ----------

    class SectionVH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val title: TextView = itemView.findViewById(R.id.sectionTitle)
        fun bind(titleRes: Int) {
            title.text = itemView.context.getString(titleRes)
        }
    }

    companion object {
        private const val TYPE_SECTION = 0
        private const val TYPE_TASK = 1
        private val ACTIVE_STATES = setOf(
            TaskState.RUNNING, TaskState.AWAITING_CONFLICT, TaskState.QUEUED
        )
    }
}
