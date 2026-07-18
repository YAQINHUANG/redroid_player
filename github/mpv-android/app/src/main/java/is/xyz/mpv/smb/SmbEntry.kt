package `is`.xyz.mpv.smb

// SMB 目录项 DTO，由 Native smb_list_dir 返回的 JSON 解析而来
data class SmbEntry(
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val mtime: Long   // 修改时间 unix 秒
) {
    // 判断是否为视频文件（按扩展名）
    fun isVideo(): Boolean {
        if (isDirectory) return false
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in VIDEO_EXTENSIONS
    }

    companion object {
        private val VIDEO_EXTENSIONS = setOf(
            "mkv", "mp4", "avi", "mov", "wmv", "flv", "ts", "m2ts",
            "webm", "mpg", "mpeg", "m4v", "3gp", "vob", "ogv"
        )
    }
}
