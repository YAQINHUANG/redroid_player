package `is`.xyz.mpv.settings

/** 路径/URI 脱敏：禁止密码出现在 HUD、日志、媒体信息 */
object PathRedactor {
    private val USER_PASS = Regex("://([^:/@]+):([^@/]+)@")
    private val PASS_QUERY = Regex("(?i)([?&])(password|passwd|pass)=[^&]*")

    fun redact(uriOrPath: String?): String {
        if (uriOrPath.isNullOrBlank()) return ""
        var s = uriOrPath.trim()
        // scheme://user:pass@host → scheme://user@host
        s = s.replace(USER_PASS, "://$1@")
        s = s.replace(PASS_QUERY, "$1$2=***")
        return s
    }

    /** 是否含明文凭证（Open URL / Intent 拦截用）；`password=***` 等脱敏占位不算明文 */
    fun containsCredentials(uriOrPath: String?): Boolean {
        if (uriOrPath.isNullOrBlank()) return false
        if (USER_PASS.containsMatchIn(uriOrPath)) return true
        // password=*** 为 redact 后的占位，不算明文
        if (Regex("(?i)[?&](password|passwd|pass)=(?!\\*\\*\\*)([^&]*)").containsMatchIn(uriOrPath)) {
            return true
        }
        return false
    }
}
