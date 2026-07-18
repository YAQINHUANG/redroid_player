package `is`.xyz.mpv.browser

import android.app.Dialog
import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import `is`.xyz.mpv.R

// 屏⑧ 视图排序设置对话框
// 选项：排序字段（名称/时间/大小）、排序方向（升序/降序）、自然数字排序、显示隐藏文件、视图模式（列表/网格/详情）
// 持久化：按 rootId 隔离（每个 SMB 根独立记忆）
class ViewSortSettingsDialog : DialogFragment() {

    interface OnSettingsChanged {
        fun onSettingsChanged()
    }

    private var rootId: Long = 0L
    private var listener: OnSettingsChanged? = null

    fun setArgs(rootId: Long, listener: OnSettingsChanged?) {
        this.rootId = rootId
        this.listener = listener
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val ctx = requireContext()
        val field = ViewSortSettings.getSortField(ctx, rootId)
        val dir = ViewSortSettings.getSortDir(ctx, rootId)
        val natural = ViewSortSettings.isNaturalSort(ctx, rootId)
        val showHidden = ViewSortSettings.isShowHidden(ctx, rootId)
        val viewMode = ViewSortSettings.getViewMode(ctx, rootId)

        // 使用多选列表承载所有选项（单选字段+开关混合）
        // 简化实现：用 AlertDialog 的 setMessage + 多个 setSingleChoiceItems 不便，
        // 改用自定义布局
        val view = requireActivity().layoutInflater.inflate(R.layout.dialog_view_sort_settings, null, false)
        // 绑定控件
        val radioField = view.findViewById<android.widget.RadioGroup>(R.id.radioSortField)
        view.findViewById<android.widget.RadioButton>(R.id.rbName).isChecked = field == SortField.NAME
        view.findViewById<android.widget.RadioButton>(R.id.rbModified).isChecked = field == SortField.MODIFIED
        view.findViewById<android.widget.RadioButton>(R.id.rbSize).isChecked = field == SortField.SIZE

        val radioDir = view.findViewById<android.widget.RadioGroup>(R.id.radioSortDir)
        view.findViewById<android.widget.RadioButton>(R.id.rbAsc).isChecked = dir == SortDir.ASC
        view.findViewById<android.widget.RadioButton>(R.id.rbDesc).isChecked = dir == SortDir.DESC

        val radioView = view.findViewById<android.widget.RadioGroup>(R.id.radioViewMode)
        view.findViewById<android.widget.RadioButton>(R.id.rbList).isChecked = viewMode == ViewMode.LIST
        view.findViewById<android.widget.RadioButton>(R.id.rbGrid).isChecked = viewMode == ViewMode.GRID
        view.findViewById<android.widget.RadioButton>(R.id.rbDetail).isChecked = viewMode == ViewMode.DETAIL

        val cbNatural = view.findViewById<android.widget.CheckBox>(R.id.cbNaturalSort)
        cbNatural.isChecked = natural
        val cbHidden = view.findViewById<android.widget.CheckBox>(R.id.cbShowHidden)
        cbHidden.isChecked = showHidden

        return AlertDialog.Builder(ctx)
            .setTitle(R.string.view_sort_settings_title)
            .setView(view)
            .setPositiveButton(R.string.dialog_ok) { _, _ ->
                val newField = when (radioField.checkedRadioButtonId) {
                    R.id.rbModified -> SortField.MODIFIED
                    R.id.rbSize -> SortField.SIZE
                    else -> SortField.NAME
                }
                val newDir = if (radioDir.checkedRadioButtonId == R.id.rbDesc) SortDir.DESC else SortDir.ASC
                val newView = when (radioView.checkedRadioButtonId) {
                    R.id.rbGrid -> ViewMode.GRID
                    R.id.rbDetail -> ViewMode.DETAIL
                    else -> ViewMode.LIST
                }
                ViewSortSettings.setSortField(ctx, rootId, newField)
                ViewSortSettings.setSortDir(ctx, rootId, newDir)
                ViewSortSettings.setViewMode(ctx, rootId, newView)
                ViewSortSettings.setNaturalSort(ctx, rootId, cbNatural.isChecked)
                ViewSortSettings.setShowHidden(ctx, rootId, cbHidden.isChecked)
                listener?.onSettingsChanged()
            }
            .setNegativeButton(R.string.dialog_cancel, null)
            .create()
    }
}
