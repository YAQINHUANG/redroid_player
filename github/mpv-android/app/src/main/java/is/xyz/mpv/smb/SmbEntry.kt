package `is`.xyz.mpv.smb

// SMB 目录项 DTO，由 Native smb_list_dir 返回的 JSON 解析而来
data class SmbEntry(
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val mtime: Long,  // 修改时间 unix 秒
    val wireType: SmbWireFileType = if (isDirectory) {
        SmbWireFileType.DIRECTORY
    } else {
        SmbWireFileType.REGULAR_FILE
    },
    val mtimeTicks: SmbTimestamp = SmbTimestamp(false, 0L),
    val changeTimeTicks: SmbTimestamp = SmbTimestamp(false, 0L),
    val fileIdentity: SmbFileIdentity = SmbFileIdentity.unavailable(),
    val storageIdentity: String? = null
) {
    init {
        require(isDirectory == (wireType == SmbWireFileType.DIRECTORY)) {
            "目录标志与稳定文件类型不一致"
        }
    }

    // 判断是否为视频文件（按扩展名）
    fun isVideo(): Boolean {
        return SmbEntryTypeClassifier.classify(this) == SmbEntryType.VIDEO
    }
}
