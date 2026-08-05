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
        return SmbEntryTypeClassifier.classify(this) == SmbEntryType.VIDEO
    }
}
