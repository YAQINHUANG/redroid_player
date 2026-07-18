package `is`.xyz.mpv.browser

import android.content.Context
import android.content.SharedPreferences

// 视图模式（屏⑧）
enum class ViewMode { LIST, GRID, DETAIL }

// 视图排序设置持久化（按 rootId 隔离，每个 SMB 根独立记忆）
// 用 SharedPreferences 存储，key 格式：sort_field_<rootId> / sort_dir_<rootId> / view_mode_<rootId> / natural_sort_<rootId> / show_hidden_<rootId>
// rootId = 0 表示全局默认（根列表页或未指定根时使用）
object ViewSortSettings {

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getSortField(context: Context, rootId: Long): SortField {
        val name = prefs(context).getString(key("sort_field", rootId), SortField.NAME.name)
        return runCatching { SortField.valueOf(name!!) }.getOrDefault(SortField.NAME)
    }

    fun setSortField(context: Context, rootId: Long, field: SortField) {
        prefs(context).edit().putString(key("sort_field", rootId), field.name).apply()
    }

    fun getSortDir(context: Context, rootId: Long): SortDir {
        val name = prefs(context).getString(key("sort_dir", rootId), SortDir.ASC.name)
        return runCatching { SortDir.valueOf(name!!) }.getOrDefault(SortDir.ASC)
    }

    fun setSortDir(context: Context, rootId: Long, dir: SortDir) {
        prefs(context).edit().putString(key("sort_dir", rootId), dir.name).apply()
    }

    fun getViewMode(context: Context, rootId: Long): ViewMode {
        val name = prefs(context).getString(key("view_mode", rootId), ViewMode.LIST.name)
        return runCatching { ViewMode.valueOf(name!!) }.getOrDefault(ViewMode.LIST)
    }

    fun setViewMode(context: Context, rootId: Long, mode: ViewMode) {
        prefs(context).edit().putString(key("view_mode", rootId), mode.name).apply()
    }

    fun isNaturalSort(context: Context, rootId: Long): Boolean =
        prefs(context).getBoolean(key("natural_sort", rootId), true)

    fun setNaturalSort(context: Context, rootId: Long, enabled: Boolean) {
        prefs(context).edit().putBoolean(key("natural_sort", rootId), enabled).apply()
    }

    fun isShowHidden(context: Context, rootId: Long): Boolean =
        prefs(context).getBoolean(key("show_hidden", rootId), false)

    fun setShowHidden(context: Context, rootId: Long, enabled: Boolean) {
        prefs(context).edit().putBoolean(key("show_hidden", rootId), enabled).apply()
    }

    private fun key(prefix: String, rootId: Long): String = "${prefix}_${rootId}"

    private const val PREFS_NAME = "view_sort_settings"
}
