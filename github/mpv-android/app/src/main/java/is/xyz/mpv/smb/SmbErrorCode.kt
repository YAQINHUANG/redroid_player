package `is`.xyz.mpv.smb

// SMB 操作稳定错误码，与 Native smb_stream.h enum 一一对应
object SmbErrorCode {
    const val OK = 0
    const val AUTH_FAILED = 1        // 认证失败
    const val PERMISSION_DENIED = 2  // 权限不足
    const val NOT_FOUND = 3          // 文件/目录不存在
    const val ALREADY_EXISTS = 4     // 已存在（新建文件夹/重命名）
    const val NOT_EMPTY = 5          // 目录非空（rmdir）
    const val TIMEOUT = 6
    const val NETWORK = 7            // 连接/网络错误
    const val PROTOCOL = 8           // SMB 协议错误
    const val TRASH_VERIFY_FAILED = 9
    const val FILE_IN_USE = 10        // 文件正在播放，禁止删除（B7 防护）
    const val NATIVE_UNAVAILABLE = 11 // JNI 未编入 APK（如 Windows 仅 Gradle 构建缺 smbAddRoot）
    const val CANCELED = 12          // 用户取消（V1.5 smb_copy_file）
    const val NO_SPACE = 13
    const val TOO_LARGE = 14
    const val REMOTE_CHANGED = 15
    const val UNSUPPORTED_TYPE = 16
    const val UNSUPPORTED_ENCODING = 17
    const val BINARY_CONTENT = 18
    const val TOO_MANY_VOLUMES = 19
    const val RECOVERY_UNTRUSTED = 20
    const val UNKNOWN = 99
}
