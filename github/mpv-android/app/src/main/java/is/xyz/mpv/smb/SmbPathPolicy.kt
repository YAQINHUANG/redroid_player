package `is`.xyz.mpv.smb

object SmbPathPolicy {
    private const val MAX_NAME_BYTES = 255
    private const val MAX_PATH_BYTES = 4095
    private const val MAX_MUTATION_DEPTH = 64

    private fun isForbiddenNameChar(value: Char): Boolean =
        value == '/' || value == '\\' || value == ':' ||
            value == '\u0000' || value.code in 0x01..0x1f || value.code in 0x7f..0x9f

    private fun segments(path: String): List<String> =
        path.split('/').filter { it.isNotEmpty() }

    fun isValidName(name: String): Boolean {
        if (!isWellFormedUtf16(name) || name.isBlank() || name == "." || name == "..") return false
        if (name.any(::isForbiddenNameChar)) return false
        if (name.endsWith('.') || name.endsWith(' ')) return false
        return name.toByteArray(Charsets.UTF_8).size <= MAX_NAME_BYTES
    }

    fun isSafePath(path: String): Boolean {
        if (!isWellFormedUtf16(path)) return false
        if (path.contains("//") || (path != "/" && path.endsWith('/'))) return false
        if (path.any { it == '\\' || it == ':' || it == '\u0000' || it.code in 0x01..0x1f || it.code in 0x7f..0x9f }) return false
        if (path.toByteArray(Charsets.UTF_8).size > MAX_PATH_BYTES) return false
        return path.split('/').none { it == "." || it == ".." } &&
            segments(path).all(::isValidName)
    }

    /** 写入、重命名和删除目标不得指向配置根。 */
    fun isSafeMutationPath(path: String): Boolean =
        isSafePath(path) && path.trim('/').isNotEmpty() && segments(path).size <= MAX_MUTATION_DEPTH

    fun isSafeArchiveEntryPath(path: String): Boolean {
        if (path.isEmpty() || path.startsWith('/') || path.endsWith('/') || path.contains("//")) return false
        val exactSegments = path.split('/')
        return isSafePath(path) &&
            exactSegments.all { it.isNotEmpty() } &&
            path.toByteArray(Charsets.UTF_8).size <= 1024 && exactSegments.size <= 64
    }

    /** 将 UI 输入规范化为 Native 使用的共享内相对路径。 */
    fun normalizeSubpath(raw: String): String? {
        val normalized = raw.trim().trim('/')
        if (normalized.isEmpty()) return ""
        return normalized.takeIf(::isSafePath)
    }

    private fun isWellFormedUtf16(value: String): Boolean {
        var index = 0
        while (index < value.length) {
            val current = value[index]
            if (current.isHighSurrogate()) {
                if (index + 1 >= value.length || !value[index + 1].isLowSurrogate()) return false
                index += 2
            } else {
                if (current.isLowSurrogate()) return false
                index++
            }
        }
        return true
    }
}
