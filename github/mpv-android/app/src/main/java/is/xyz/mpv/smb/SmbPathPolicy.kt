package `is`.xyz.mpv.smb

object SmbPathPolicy {
    private const val MAX_NAME_BYTES = 255
    private const val MAX_PATH_BYTES = 4095

    fun isValidName(name: String): Boolean {
        if (name.isBlank() || name == "." || name == "..") return false
        if (name.any { it == '/' || it == '\\' || it == '\u0000' }) return false
        return name.toByteArray(Charsets.UTF_8).size <= MAX_NAME_BYTES
    }

    fun isSafePath(path: String): Boolean {
        if (path.any { it == '\\' || it == '\u0000' }) return false
        if (path.toByteArray(Charsets.UTF_8).size > MAX_PATH_BYTES) return false
        return path.split('/').none { it == "." || it == ".." }
    }

    /** 写入、重命名和删除目标不得指向配置根。 */
    fun isSafeMutationPath(path: String): Boolean =
        isSafePath(path) && path.trim('/').isNotEmpty()

    /** 将 UI 输入规范化为 Native 使用的共享内相对路径。 */
    fun normalizeSubpath(raw: String): String? {
        val normalized = raw.trim().trim('/')
        if (normalized.isEmpty()) return ""
        return normalized.takeIf(::isSafePath)
    }
}
