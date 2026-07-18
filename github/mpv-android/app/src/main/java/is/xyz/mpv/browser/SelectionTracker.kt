package `is`.xyz.mpv.browser

// 选择模式状态跟踪器
// 线程安全：仅在主线程访问（UI 交互）
class SelectionTracker {
    private val selected = mutableSetOf<Long>()

    // 切换某项选中状态
    fun toggle(id: Long) {
        if (!selected.add(id)) selected.remove(id)
    }

    // 全选给定列表
    fun selectAll(ids: List<Long>) {
        selected.clear()
        selected.addAll(ids)
    }

    // 反选：给定列表中未选的变为选中，已选的取消
    fun invertSelection(ids: List<Long>) {
        val newSel = ids.filter { it !in selected }.toMutableSet()
        selected.clear()
        selected.addAll(newSel)
    }

    // 退出选择模式：清除所有选中
    fun exitSelectionMode() {
        selected.clear()
    }

    fun isSelected(id: Long): Boolean = id in selected

    fun selectedCount(): Int = selected.size

    fun getSelectedIds(): List<Long> = selected.toList()
}
