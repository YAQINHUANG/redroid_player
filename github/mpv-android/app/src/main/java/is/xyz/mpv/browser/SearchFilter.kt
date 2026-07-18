package `is`.xyz.mpv.browser

import `is`.xyz.mpv.smb.SmbEntry

// 类型筛选枚举（V1 仅支持 VIDEO；后续可扩展 DIRECTORY 等）
enum class EntryType {
    VIDEO  // 仅视频文件（按 SmbEntry.isVideo() 判定）
}

// 当前已加载目录搜索过滤器
// - query: 名称子串匹配（大小写不敏感），空串表示不按名称过滤
// - type: 类型筛选，null 表示不按类型过滤
// 切换目录清空结果由 FileBrowserFragment 在 onDirectoryChanged 时将 query 置空保证
object SearchFilter {
    fun filter(entries: List<SmbEntry>, query: String, type: EntryType?): List<SmbEntry> {
        val q = query.trim()
        val byName = if (q.isEmpty()) entries
                     else entries.filter { it.name.contains(q, ignoreCase = true) }
        return when (type) {
            null -> byName
            EntryType.VIDEO -> byName.filter { it.isVideo() }
        }
    }
}
