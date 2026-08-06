package `is`.xyz.mpv.smb

/** Native 与 Kotlin 共用的稳定文件类型；未知 wire 值必须拒绝。 */
enum class SmbWireFileType(val wireValue: Int) {
    OTHER(0),
    REGULAR_FILE(1),
    DIRECTORY(2),
    SYMLINK(3);

    companion object {
        fun fromWire(value: Int): SmbWireFileType? = values().firstOrNull { it.wireValue == value }
    }
}

/** SMB 时间戳；不可用时 ticks 必须为零，避免把秒值伪装成精确时间。 */
data class SmbTimestamp(
    val available: Boolean,
    val ticksSince1601: Long
) {
    init {
        require(available || ticksSince1601 == 0L) { "不可用时间戳必须为零" }
        require(ticksSince1601 >= 0L) { "时间戳不能为负数" }
    }
}

/** 仅接受 16 位小写十六进制身份值，不接受 JSON 数字或 SMB2 handle。 */
data class SmbFileIdentity(
    val available: Boolean,
    val indexHex: String
) {
    init {
        if (available) {
            require(indexHex.matches(Regex("[0-9a-f]{16}"))) { "文件身份格式无效" }
            require(indexHex != "0000000000000000") { "文件身份不能为零" }
        } else {
            require(indexHex.isEmpty()) { "不可用文件身份必须为空" }
        }
    }

    companion object {
        fun unavailable() = SmbFileIdentity(false, "")

        fun fromWire(value: String?): SmbFileIdentity {
            if (value.isNullOrEmpty()) return unavailable()
            return SmbFileIdentity(true, value)
        }
    }
}
