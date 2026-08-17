package `is`.xyz.mpv.smb

// SMB URI 构造与解析工具
// URI 格式: nassmb://smb/r<rootId>/<path-within-share>
// r 前缀 + 数字避免与含数字文件夹名（如 "2026"）冲突
object SmbUriBuilder {
    private const val PREFIX = "nassmb://smb/"

    // 组装 rootId 与共享内路径为 nassmb URI
    fun build(rootId: Long, pathInShare: String): String {
        val p = pathInShare.trimStart('/')
        return "${PREFIX}r${rootId}/${p}"
    }

    // 解析 URI，返回 (rootId, path)；无 r 前缀时 rootId 为 null（降级默认根）
    fun parse(uri: String): Pair<Long?, String> {
        val rest = uri.removePrefix(PREFIX)
        val slash = rest.indexOf('/')
        if (slash < 0) return Pair(null, rest)
        val first = rest.substring(0, slash)
        val path = rest.substring(slash + 1)
        // 仅当首段以 'r' 开头且 r 后为纯数字时提取 rootId
        if (first.startsWith("r") && first.length > 1) {
            val numStr = first.substring(1)
            val rootId = numStr.toLongOrNull()
            if (rootId != null) return Pair(rootId, path)
        }
        // 无 r 前缀或 r 后非数字 → 降级，path 为完整 rest
        return Pair(null, rest)
    }

    /** 导出 nassmb 入口使用的严格 V1 解析，不允许回退到默认根。 */
    fun parseStrict(uri: String): Pair<Long, String>? {
        if (!uri.startsWith(PREFIX)) return null
        val rest = uri.removePrefix(PREFIX)
        val slash = rest.indexOf('/')
        if (slash <= 1) return null
        val first = rest.substring(0, slash)
        if (first[0] != 'r' || first.substring(1).any { !it.isDigit() }) return null
        val rootId = first.substring(1).toLongOrNull() ?: return null
        val path = rest.substring(slash + 1)
        if (path.isEmpty()) return null
        return rootId to path
    }
}
