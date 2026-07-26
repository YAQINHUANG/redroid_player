package `is`.xyz.mpv.fileoperation

import `is`.xyz.mpv.R
import `is`.xyz.mpv.data.KeystoreCrypto
import `is`.xyz.mpv.data.dao.ManualSmbRootDao
import `is`.xyz.mpv.smb.SmbRepository
import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.TextView
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 冲突处理对话框（原型㉚）。
 *
 * 展示：覆盖 / 跳过 / 重命名(显示建议名 `a(1).mkv`) / 取消(=取消整个任务) + 应用于全部。
 * - 建议名通过 [FileOperationManager.suggestRename] 异步探测（生产走 SmbRepository.stat）。
 * - 用户决策后调用 [FileOperationManager.resolveConflict]（覆盖/跳过/重命名）或 [FileOperationManager.cancel]（取消=取消整个任务）。
 */
class ConflictDialogFragment : DialogFragment() {

    private var taskId: String = ""
    private var dstRootId: Long = 0L
    private var srcPath: String = ""
    private var dstPath: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_TITLE, 0)
        arguments?.let {
            taskId = it.getString(ARG_TASK_ID, "")
            dstRootId = it.getLong(ARG_DST_ROOT_ID, 0L)
            srcPath = it.getString(ARG_SRC_PATH, "")
            dstPath = it.getString(ARG_DST_PATH, "")
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val view = inflater.inflate(R.layout.dialog_conflict, container, false)

        val title = view.findViewById<TextView>(R.id.conflictTitle)
        val subtitle = view.findViewById<TextView>(R.id.conflictExists)
        val btnOverwrite = view.findViewById<Button>(R.id.btnOverwrite)
        val btnSkip = view.findViewById<Button>(R.id.btnSkip)
        val btnRename = view.findViewById<Button>(R.id.btnRename)
        val btnCancel = view.findViewById<Button>(R.id.btnCancel)
        val applyToAll = view.findViewById<CheckBox>(R.id.applyToAll)

        title.text = getString(R.string.file_op_conflict_title)
        val name = dstPath.substringAfterLast('/')
        val dir = dstPath.substringBeforeLast('/', missingDelimiterValue = "")

        // 异步加载目标根显示名，避免主线程读 SharedPreferences；
        // 显示完整路径：`//host/share/<dir>` 或 `//host/share`（根目录粘贴时 dir 为空）
        lifecycleScope.launch {
            val dstDisplay = buildDstDisplay(dir)
            subtitle.text = getString(R.string.file_op_conflict_exists, name, dstDisplay)
        }

        // 异步探测重命名建议名（a(1).mkv 等）
        lifecycleScope.launch {
            val suggested = FileOperationService.getManager(requireContext()).suggestRename(dstRootId, dstPath)
            val sName = if (suggested != null) suggested.substringAfterLast('/') else "$name(1)"
            btnRename.text = getString(R.string.file_op_rename_to, sName)
        }

        btnOverwrite.setOnClickListener { resolve(ConflictResolution.OVERWRITE, applyToAll.isChecked) }
        btnSkip.setOnClickListener { resolve(ConflictResolution.SKIP, applyToAll.isChecked) }
        btnRename.setOnClickListener { resolve(ConflictResolution.RENAME, applyToAll.isChecked) }
        btnCancel.setOnClickListener { cancelTask() }

        return view
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.9).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT
        )
    }

    private fun resolve(resolution: ConflictResolution, applyToAll: Boolean) {
        lifecycleScope.launch {
            FileOperationService.getManager(requireContext())
                .resolveConflict(taskId, ConflictDecision(resolution, applyToAll))
        }
        dismiss()
    }

    private fun cancelTask() {
        // 取消=取消整个任务（触发清理，非 SKIP）
        FileOperationService.getManager(requireContext()).cancel(taskId)
        dismiss()
    }

    /**
     * 构建目标路径显示串：`//host/share/<dir>` 或 `//host/share`（dir 为空时）。
     * 查询失败回退为 dir 或 "/"（dir 也为空时）。
     */
    private suspend fun buildDstDisplay(dir: String): String {
        val ctx = context ?: return if (dir.isEmpty()) "/" else dir
        val root = withContext(Dispatchers.IO) {
            try {
                SmbRepository(ManualSmbRootDao(ctx), KeystoreCrypto)
                    .listRoots().firstOrNull { it.id == dstRootId }
            } catch (_: Exception) {
                null
            }
        } ?: return if (dir.isEmpty()) "/" else dir
        val base = "//${root.host}/${root.share}"
        return if (dir.isEmpty()) base else "$base/$dir"
    }

    companion object {
        private const val ARG_TASK_ID = "task_id"
        private const val ARG_DST_ROOT_ID = "dst_root_id"
        private const val ARG_SRC_PATH = "src_path"
        private const val ARG_DST_PATH = "dst_path"

        fun newInstance(taskId: String, dstRootId: Long, srcPath: String, dstPath: String): ConflictDialogFragment {
            val f = ConflictDialogFragment()
            f.arguments = Bundle().apply {
                putString(ARG_TASK_ID, taskId)
                putLong(ARG_DST_ROOT_ID, dstRootId)
                putString(ARG_SRC_PATH, srcPath)
                putString(ARG_DST_PATH, dstPath)
            }
            return f
        }
    }
}
